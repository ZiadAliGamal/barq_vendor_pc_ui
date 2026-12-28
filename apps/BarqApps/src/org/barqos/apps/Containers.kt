package org.barqos.apps

import android.content.Context
import android.net.ConnectivityManager
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.net.NetworkCapabilities
import android.os.ParcelFileDescriptor
import android.system.Os
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Base64
import org.barqos.apps.core.LineReader
import org.json.JSONArray
import org.json.JSONObject

data class Container(val name: String, val distro: String, val release: String, val user: String, val isOwnHome: Boolean, val isRunning: Boolean = false, val created: Long = 0) {
    /** Where the person's files are inside. */
    val home get() = if (isOwnHome) "/mnt/android" else "/home/$user"
}

/** The service said no; [code] is one of its error names. */
class Refused(val code: String) : IOException(code)

/**
 * The system's service for Linux containers (pc-containerd, a part of the Terminal; its PROTOCOL.md describes this). One line of
 * JSON each way, over a socket that only the system's own apps may open. Everything here blocks.
 */
object Containers {
    private const val SOCKET = "pc-containerd"
    private const val MAX_DNS = 3
    private const val LINE = 1024
    /** The other commands answer within moments. A service that hangs must not keep a page, or the start of the desktop's programs, waiting for good. */
    private val LONG = setOf("create", "provision", "delete", "start", "stats")
    private const val ANSWER_MS = 90_000

    fun list(): List<Container> = ask("list") { reply, _ ->
        val all = reply.optJSONArray("containers") ?: JSONArray()
        (0 until all.length()).map { containerOf(all.getJSONObject(it)) }
    }

    /** [source] is a pipe that gives the plain tar. */
    fun create(name: String, distro: String, release: String, user: String, source: FileDescriptor, onBytes: (Long) -> Unit): Container =
        ask("create", mapOf("name" to name, "distro" to distro, "release" to release, "user" to user), source, { onBytes(it.optLong("bytes")) }) { reply, _ ->
            containerOf(reply.getJSONObject("container"))
        }

    /** Sound and graphics, which takes minutes. */
    fun provision(context: Context, name: String) = ask("provision", mapOf("name" to name) + network(context)) { _, _ -> }

    fun start(context: Context, name: String) = ask("start", mapOf("name" to name) + network(context)) { _, _ -> }

    fun delete(name: String) = ask("delete", mapOf("name" to name)) { _, _ -> }

    fun sizeOf(name: String): Long? = ask("stats", mapOf("name" to name)) { reply, _ -> reply.optLong("disk_bytes", -1).takeIf { it >= 0 } }

    /** Starts a program with windows and does not wait for it. */
    fun open(name: String, words: List<String>) = ask("exec", mapOf("name" to name, "argv" to JSONArray(words))) { _, _ -> }

    /** Runs a program without windows to its end. [onLine] gets what it prints; closing [stopper] ends it early. */
    fun run(name: String, words: List<String>, values: Map<String, String> = emptyMap(), isRoot: Boolean = false, stopper: Stopper = Stopper(), onLine: (String) -> Unit) {
        val request = mutableMapOf<String, Any?>("name" to name, "argv" to JSONArray(words), "env" to JSONObject(values), "pty" to true, "rows" to 50, "cols" to 1000)
        if (isRoot) request["user"] = "root"
        val terminal = ask("exec", request) { _, file -> file ?: throw IOException("no terminal") }
        stopper.watch(terminal)
        val lines = LineReader(onLine)
        val buffer = ByteArray(16 * 1024)
        terminal.use {
            FileInputStream(it.fileDescriptor).let { input ->
                // The terminal answers with an error instead of an end when the program is gone.
                while (true) lines.add(buffer, runCatching { input.read(buffer) }.getOrDefault(-1).takeIf { n -> n > 0 } ?: break)
            }
        }
        lines.finish()
        if (stopper.isStopped) throw Refused("cancelled")
    }

    /** Writes [bytes] into the file [path], as the container's root. */
    fun put(name: String, path: String, bytes: ByteArray) {
        // A terminal carries text: base64 there, and a file again inside. It must not send back what it gets.
        // It takes its place when all of it is there: a half one of a setup that broke off would be used.
        val write = "stty -echo && echo @ready && base64 -d >\"$0.new\" && [ \"$(stat -c %s \"$0.new\")\" = \"$1\" ] && mv -f \"$0.new\" \"$0\" && echo @done"
        val words = listOf("sh", "-c", write, path, bytes.size.toString())
        val terminal = ask("exec", mapOf("name" to name, "user" to "root", "argv" to JSONArray(words), "pty" to true)) { _, file -> file ?: throw IOException("no terminal") }
        terminal.use {
            val input = FileInputStream(it.fileDescriptor)
            if (!waitFor(input, "@ready")) throw IOException("$path: no answer")
            FileOutputStream(it.fileDescriptor).run {
                write(Base64.getMimeEncoder(LINE, "\n".toByteArray()).encode(bytes))
                // The end of a file, in a terminal's words.
                write(byteArrayOf('\n'.code.toByte(), 4))
                flush()
            }
            if (!waitFor(input, "@done")) throw IOException("$path: not written")
        }
    }

    private fun waitFor(input: FileInputStream, word: String): Boolean {
        var isThere = false
        val lines = LineReader { if (it.trim() == word) isThere = true }
        val buffer = ByteArray(1024)
        while (!isThere) lines.add(buffer, runCatching { input.read(buffer) }.getOrDefault(-1).takeIf { it > 0 } ?: return false)
        return true
    }

    /** Ends what [run] waits for: a program whose terminal closes gets SIGHUP. */
    class Stopper {
        @Volatile var isStopped = false
            private set
        private var terminal: ParcelFileDescriptor? = null

        @Synchronized fun watch(file: ParcelFileDescriptor) {
            terminal = file
            if (isStopped) file.close()
        }

        @Synchronized fun stop() {
            isStopped = true
            runCatching { terminal?.close() }
        }
    }

    private fun containerOf(json: JSONObject) =
        Container(json.getString("name"), json.optString("distro"), json.optString("release"), json.optString("user", "user"), json.optBoolean("own_home"),
            json.optString("state") == "running", json.optLong("created"))

    /** The name servers for the container, and the VPN that it may follow (the Terminal's NetworkInfo). */
    private fun network(context: Context): Map<String, Any?> {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val active = connectivity.activeNetwork ?: return emptyMap()
        fun has(network: android.net.Network, transport: Int) = connectivity.getNetworkCapabilities(network)?.hasTransport(transport) == true
        fun serversOf(network: android.net.Network) =
            JSONArray(connectivity.getLinkProperties(network)?.dnsServers.orEmpty().mapNotNull { it.hostAddress }.filterNot { '%' in it }.take(MAX_DNS))
        if (!has(active, NetworkCapabilities.TRANSPORT_VPN)) return mapOf("dns" to serversOf(active), "vpn_net_id" to 0, "vpn_dns" to JSONArray())
        @Suppress("DEPRECATION")
        val below = connectivity.allNetworks.firstOrNull {
            !has(it, NetworkCapabilities.TRANSPORT_VPN) &&
                connectivity.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        } ?: active
        // A network's handle is its number, moved up, and a magic number.
        return mapOf("dns" to serversOf(below), "vpn_net_id" to (active.networkHandle shr 32).toInt(), "vpn_dns" to serversOf(active))
    }

    private fun <T> ask(
        command: String,
        members: Map<String, Any?> = emptyMap(),
        file: FileDescriptor? = null,
        onEvent: (JSONObject) -> Unit = {},
        answer: (JSONObject, ParcelFileDescriptor?) -> T,
    ): T = Connection(if (command in LONG) 0 else ANSWER_MS).use { connection ->
        connection.send(JSONObject(members + mapOf("id" to 1, "cmd" to command)), file)
        while (true) {
            val reply = connection.read()
            if (reply.has("event")) {
                onEvent(reply)
                continue
            }
            if (!reply.optBoolean("ok")) throw Refused(reply.optString("error", "io"))
            return answer(reply, connection.takeFile())
        }
        @Suppress("UNREACHABLE_CODE")
        error("the loop returns")
    }

    private class Connection(patience: Int) : Closeable {
        private val socket = LocalSocket().apply {
            connect(LocalSocketAddress(SOCKET, LocalSocketAddress.Namespace.RESERVED))
            soTimeout = patience
        }
        private val line = ByteArrayOutputStream()
        private val files = ArrayDeque<ParcelFileDescriptor>()
        private val one = ByteArray(1)

        fun send(request: JSONObject, file: FileDescriptor?) {
            socket.setFileDescriptorsForSend(file?.let { arrayOf(it) })
            socket.outputStream.write("$request\n".toByteArray())
            socket.outputStream.flush()
            socket.setFileDescriptorsForSend(null)
        }

        fun read(): JSONObject {
            line.reset()
            while (socket.inputStream.read(one) == 1) {
                // They come as plain numbers that nobody closes, and a terminal that stays open somewhere keeps its program running.
                socket.ancillaryFileDescriptors?.forEach { files += ParcelFileDescriptor.dup(it); Os.close(it) }
                if (one[0] == '\n'.code.toByte()) return JSONObject(line.toString(Charsets.UTF_8.name()))
                line.write(one[0].toInt())
            }
            throw IOException("the container service hung up")
        }

        fun takeFile(): ParcelFileDescriptor? = files.removeFirstOrNull()

        override fun close() {
            files.forEach { it.close() }
            socket.close()
        }
    }
}
