package org.barqos.apps

import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Downloads. What breaks off goes on where it was, and a server that has too much to do gets some time. Everything here blocks. */
object Network {
    private const val TAG = "BarqApps"
    private const val TIMEOUT_MS = 30_000
    private const val TRIES = 6
    private const val TOO_MANY = 429
    private const val BUFFER = 256 * 1024

    /** What is at [url], a small text. */
    fun read(url: String, stopper: Containers.Stopper): String = Remote(url, 0, null, stopper).use { it.readBytes().decodeToString() }

    /** The SHA-256 of what came. */
    fun download(url: String, file: File, stopper: Containers.Stopper, onPart: (Float) -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Remote(url, 0, null, stopper).use { input ->
            file.outputStream().use { output ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    val count = input.read(buffer).takeIf { it >= 0 } ?: break
                    output.write(buffer, 0, count)
                    digest.update(buffer, 0, count)
                    input.end?.let { onPart(input.at.toFloat() / it) }
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** The bytes of a file from [from] until [to], while they come in. [onBytes] gets how many came. */
    fun part(url: String, from: Long, to: Long, stopper: Containers.Stopper, onBytes: (Long) -> Unit, use: (InputStream) -> Unit) =
        Remote(url, from, to, stopper) { onBytes(it - from) }.use(use)

    /** All bytes of a file whose server may not go on where it broke off: then it begins again. [use] may stop before the end. */
    fun whole(url: String, stopper: Containers.Stopper, onBytes: (Long) -> Unit, use: (InputStream) -> Unit) {
        repeat(TRIES) { again ->
            try {
                return Remote(url, 0, null, stopper, onBytes).use(use)
            } catch (e: IOException) {
                if (stopper.isStopped || again == TRIES - 1 || (e is SetupFailure && e.reason != "offline")) throw e
                Log.w(TAG, "$url: $e, again")
                Thread.sleep(2000L * (again + 1))
            }
        }
    }

    /** [at] is the next byte, [end] the one after the last, as soon as it is known. */
    private class Remote(val url: String, @Volatile var at: Long, var end: Long?, val stopper: Containers.Stopper, val onMove: (Long) -> Unit = {}) : InputStream() {
        private val isPart = at > 0 || end != null
        private var connection = connect()
        private var stream = connection.inputStream

        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            var again = 0
            while (true) {
                if (stopper.isStopped) throw SetupFailure("cancelled")
                try {
                    val count = stream.read(buffer, offset, length)
                    if (count >= 0) at += count
                    if (count > 0) onMove(at)
                    if (count >= 0 || end.let { it == null || at >= it }) return count
                    throw IOException("ended early")
                } catch (e: IOException) {
                    Log.w(TAG, "$at of $end: $e")
                    if (again++ == TRIES || end == null) throw SetupFailure("offline")
                    Thread.sleep(2000L * again)
                    connection.disconnect()
                    connection = connect()
                    stream = connection.inputStream
                }
            }
        }

        override fun close() {
            // A connection with much left to come is not worth reading to its end.
            connection.disconnect()
        }

        private fun connect(): HttpURLConnection {
            repeat(TRIES) { again ->
                if (stopper.isStopped) throw SetupFailure("cancelled")
                val new = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    setRequestProperty("Accept-Encoding", "identity")
                    if (isPart || at > 0) setRequestProperty("Range", "bytes=$at-${end?.minus(1) ?: ""}")
                }
                val code = try {
                    new.responseCode
                } catch (e: IOException) {
                    Log.w(TAG, "$url: $e")
                    0
                }
                if (code == if (isPart || at > 0) HttpURLConnection.HTTP_PARTIAL else HttpURLConnection.HTTP_OK) {
                    if (end == null) end = new.contentLengthLong.takeIf { it >= 0 }?.plus(at)
                    return new
                }
                Log.w(TAG, "$code $url")
                val wait = new.getHeaderField("Retry-After")?.toLongOrNull()
                new.disconnect()
                // Without a connection the third try is the last; an answer that will not change is one.
                if (code == 0 && again > 1 || code in 1..<TOO_MANY || code in TOO_MANY + 1..<500) throw SetupFailure("offline")
                Thread.sleep((wait ?: if (code == 0) 3L else 15L * (again + 1)).coerceIn(1, 90) * 1000)
            }
            throw SetupFailure("offline")
        }
    }
}
