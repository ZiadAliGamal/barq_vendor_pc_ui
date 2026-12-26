package org.barqos.apps

import android.net.LocalSocket
import android.net.LocalSocketAddress
import java.io.FileDescriptor
import java.io.IOException
import org.barqos.apps.core.Words

/**
 * The service that writes on the disk Barq OS starts from (pc-installd, a part of the installer; its README describes the lines).
 * What it lays over the system stays through updates. Blocks.
 */
object Installer {
    private const val SERVICE = "pc_installd"
    private const val TRIES = 25
    private const val WAIT_MS = 200L

    /** The names of what is laid over the system, or will be after the next start. */
    fun addons(): List<String> = ask(Words("ADDONS")).filter { it.word == "ADDON" }.mapNotNull { it.fields["name"] }

    /** [file] is the add-on's zip. [onPart] gets 0 to 1. */
    fun add(file: FileDescriptor, locale: String, onPart: (Float) -> Unit) {
        ask(Words("APPLY_PACKAGE", mapOf("locale" to locale)), file) { line -> line.fields["percent"]?.toFloatOrNull()?.let { onPart(it / 100) } }
    }

    fun remove(name: String) {
        ask(Words("REMOVE_ADDON", mapOf("name" to name)))
    }

    /** Every line up to the one that ends the answer; [Refused] when that says no. */
    private fun ask(request: Words, file: FileDescriptor? = null, onLine: (Words) -> Unit = {}): List<Words> = connect().use { socket ->
        socket.setFileDescriptorsForSend(file?.let { arrayOf(it) })
        socket.outputStream.write(request.line().toByteArray())
        socket.outputStream.flush()
        socket.setFileDescriptorsForSend(null)
        val lines = mutableListOf<Words>()
        for (text in socket.inputStream.bufferedReader().lineSequence()) {
            val line = Words.of(text)
            if (line.word == "ERR") throw Refused(line.fields["code"] ?: line.fields["error"] ?: text.removePrefix("ERR ").trim())
            lines += line
            onLine(line)
            if (line.word == "OK") return lines
        }
        throw IOException("the install service hung up")
    }

    private fun connect(): LocalSocket {
        tryConnect()?.let { return it }
        ProcessBuilder("/system/bin/setprop", "ctl.start", SERVICE).start().waitFor()
        repeat(TRIES) {
            Thread.sleep(WAIT_MS)
            tryConnect()?.let { return it }
        }
        throw IOException("no install service")
    }

    private fun tryConnect(): LocalSocket? {
        val socket = LocalSocket()
        return try {
            socket.apply { connect(LocalSocketAddress(SERVICE, LocalSocketAddress.Namespace.RESERVED)) }
        } catch (e: IOException) {
            socket.close()
            null
        }
    }
}
