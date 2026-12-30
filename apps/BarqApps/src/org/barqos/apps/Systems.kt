package org.barqos.apps

import android.app.ActivityManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.util.Log
import java.io.FileNotFoundException
import kotlin.concurrent.thread

/**
 * The files of Ubuntu, Windows and Mac beside Android's in the Files app. They are in the container, where Android cannot look, so a small
 * server in it (barq-files.py) has them as a network folder, on this computer only, and the Files app opens that for all apps. It reads from
 * the settings which of them there are (Systems.java there), and asks here for the way when somebody opens one.
 */
object Systems {
    private const val TAG = "BarqApps"
    private const val SETTING = "barq_systems"
    const val FILES = "org.lineageos.pcfiles"
    const val DIAGNOSTICS = "org.lineageos.pcdiagnostics"
    private val NAMES = mapOf(Part.UBUNTU to "ubuntu", Part.WINDOWS to "windows", Part.MAC to "mac")

    /** After every look at what is on. */
    fun tell(context: Context) {
        val states = Setup.states.value
        if (NAMES.keys.any { states[it] is State.Looking || states[it] is State.Working }) return
        val now = NAMES.filterKeys { states[it]?.opensPrograms == true }.values.joinToString(" ")
        runCatching {
            if (Settings.Secure.getString(context.contentResolver, SETTING).orEmpty() == now) return
            Settings.Secure.putString(context.contentResolver, SETTING, now)
            // It reads that when it starts. One that somebody looks at stays.
            context.getSystemService(ActivityManager::class.java).killBackgroundProcesses(FILES)
        }.onFailure { Log.w(TAG, "the systems for the files: $it") }
    }

    /** Where the server is, and its password. Blocks. */
    fun way(context: Context): Bundle? {
        if (Setup.states.value[Part.UBUNTU]?.opensPrograms != true) Setup.look(context)
        val container = Setup.container() ?: return null
        Containers.start(context, container.name)
        var found: Bundle? = null
        Containers.run(container.name, listOf("python3", "/usr/local/lib/barq/files.py", "start")) { line ->
            val words = line.trim().split(' ')
            if (words.size == 3 && words[0] == "@files") found = Bundle().apply { putInt("port", words[1].toInt()); putString("password", words[2]) }
        }
        return found
    }
}

/** For the system's own apps alone: Files, and Diagnostics for its saved logs. */
class SystemsProvider : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = only(Systems.FILES)
        if (method != "way") return null
        return runCatching { Systems.way(context) }.onFailure { Log.w("BarqApps", "the files: $it") }.getOrNull()
    }

    /** What the programs left, while Ubuntu runs: nothing starts for it. */
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val context = only(Systems.DIAGNOSTICS)
        if (uri.lastPathSegment != "programs.txt" || mode != "r") throw FileNotFoundException(uri.toString())
        val (from, to) = ParcelFileDescriptor.createPipe()
        thread {
            ParcelFileDescriptor.AutoCloseOutputStream(to).bufferedWriter().use { out ->
                runCatching {
                    val container = Setup.container()
                    out.write("${Setup.states.value}\n$container\n\n")
                    if (container?.isRunning == true) {
                        val script = context.assets.open("log.sh").use { it.readBytes().decodeToString() }
                        Containers.run(container.name, listOf("sh", "-c", script)) { out.write("$it\n") }
                    }
                }.onFailure { runCatching { out.write("$it\n") } }
            }
        }
        return from
    }

    private fun only(app: String): Context {
        val context = requireNotNull(context)
        val isSystem = runCatching { context.packageManager.getApplicationInfo(app, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 }.getOrDefault(false)
        if (callingPackage != app || !isSystem) throw SecurityException("not for $callingPackage")
        return context
    }

    override fun onCreate() = true
    override fun query(uri: Uri, columns: Array<String>?, which: String?, values: Array<String>?, order: String?) = null
    override fun getType(uri: Uri) = "text/plain"
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, which: String?, values: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, which: String?, arguments: Array<String>?) = 0
}
