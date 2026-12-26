package org.barqos.apps

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.util.Timer
import kotlin.concurrent.schedule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.barqos.apps.core.Host

/**
 * Runs the same test program in every system that is turned on (speed/ in this app's sources). For Android and for the processor of
 * phones it is a part of the system; the others find it where [send] puts it.
 */
class Speed(private val context: Context) {
    private var stopper = Containers.Stopper()
    @Volatile private var process: Process? = null
    @Volatile private var isStopped = false

    /** Those that can be measured now. Blocks. */
    fun hosts(): List<Host> {
        Setup.look(context)
        val states = Setup.states.value
        fun isOn(part: Part) = states[part]?.isUsable == true
        return Host.entries.filter { host ->
            when (host) {
                Host.ANDROID -> File(ANDROID).exists()
                Host.ARM -> File(ARM).exists() && Build.SUPPORTED_64_BIT_ABIS.any { it.startsWith("arm") }
                Host.UBUNTU -> isOn(Part.UBUNTU)
                Host.WINDOWS -> isOn(Part.WINDOWS)
                Host.MAC -> isOn(Part.MAC)
            }
        }
    }

    /** [onLine] gets each result as it comes. */
    suspend fun measure(host: Host, onLine: (String) -> Unit) = withContext(Dispatchers.IO) {
        when (host) {
            Host.ANDROID -> android(ANDROID, Build.SUPPORTED_32_BIT_ABIS.any { it.startsWith("x86") }, onLine)
            Host.ARM -> android(ARM, Build.SUPPORTED_32_BIT_ABIS.any { it.startsWith("arm") }, onLine)
            Host.UBUNTU -> inside(listOf("sh", "-c", "$FOLDER/ubuntu works \"\$HOME\"; $FOLDER/ubuntu32; $FOLDER/ubuntu measure /var/tmp"), onLine)
            Host.WINDOWS -> inside(listOf("sh", "-c", "barq-windows speed works; barq-windows speed measure"), onLine)
            Host.MAC -> inside(listOf("sh", "-c", "barq-mac speed works; barq-mac speed measure"), onLine)
        }
    }

    fun stop() {
        isStopped = true
        process?.destroyForcibly()
        stopper.stop()
    }

    private fun android(program: String, has32: Boolean, onLine: (String) -> Unit) {
        onLine("@32 " + if (has32) "yes" else "no")
        // Android's apps reach the person's files through the system, which nothing has to prove.
        for (words in listOf(listOf(program, "works", "."), listOf(program, "measure", context.cacheDir.path))) {
            if (isStopped) return
            val started = ProcessBuilder(words).directory(context.cacheDir).redirectErrorStream(true).start().also { process = it }
            withLimit({ started.destroyForcibly() }) { started.inputStream.bufferedReader().forEachLine { if (!it.startsWith("@files no")) onLine(it) } }
            started.waitFor().takeIf { it != 0 }?.let { Log.w(TAG, "$words ended with $it") }
        }
    }

    private fun inside(words: List<String>, onLine: (String) -> Unit) {
        val container = Setup.container() ?: return
        Containers.start(context, container.name)
        send(container)
        if (isStopped) return
        val its = Containers.Stopper().also { stopper = it }
        withLimit(its::stop) { runCatching { Containers.run(container.name, words, stopper = its, onLine = onLine) } }
    }

    private fun send(container: Container) {
        val data = context.assets.open("speed.tar.xz").use { it.readBytes() }
        Containers.run(container.name, listOf("mkdir", "-p", FOLDER), isRoot = true) {}
        Containers.put(container.name, "$FOLDER/all.tar.xz", data)
        Containers.run(container.name, listOf("tar", "-C", FOLDER, "-xJf", "$FOLDER/all.tar.xz", "--no-same-owner"), isRoot = true) {}
    }

    /** A program that hangs must not hold up the others. */
    private fun withLimit(stop: () -> Unit, work: () -> Unit) {
        val timer = Timer(true).apply { schedule(LIMIT_MS) { stop() } }
        try { work() } finally { timer.cancel() }
    }

    companion object {
        private const val TAG = "BarqApps"
        private const val ANDROID = "/system/system_ext/bin/barq-speed"
        private const val ARM = "/system/system_ext/bin/barq-speed-arm64"
        private const val FOLDER = "/usr/local/lib/barq/speed"
        private const val LIMIT_MS = 120_000L

        /** How many lines a system sends, for the bar that shows how far it is. */
        fun linesOf(host: Host) = when (host) {
            Host.WINDOWS -> 16
            else -> 13
        }
    }
}
