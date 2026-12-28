package org.barqos.apps

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A program in the start menu: its file, its name there, and the version of Windows that it sees ("default": that of all). */
data class StartProgram(val file: String, val name: String, val version: String)

/** An installed Windows program, by the number or name that Windows keeps it under. */
data class WindowsProgram(val id: String, val name: String)

/** [shown] is the folder's place in the person's files, empty for all of them; null when it is elsewhere. */
data class Drive(val letter: String, val folder: String, val shown: String?)

/** Everything on the Windows page, by the names that assets/barq-windows has for it. */
data class WindowsState(
    val settings: Map<String, String> = emptyMap(),
    val programs: List<StartProgram> = emptyList(),
    /** Null while it is being asked for: that starts Windows. */
    val installed: List<WindowsProgram>? = null,
    val drives: List<Drive> = emptyList(),
    val parts: Map<String, Boolean> = emptyMap(),
)

/** Windows' settings and tools, all through barq-windows in the container. */
object Windows {
    private const val TOOL = "barq-windows"

    private suspend fun <T> blocking(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun linesOf(container: Container, vararg words: String, isRoot: Boolean = false): List<String> =
        buildList { Containers.run(container.name, listOf(TOOL, *words), isRoot = isRoot) { add(it) } }

    private fun fields(line: String, count: Int) = line.split('\t', limit = count).map { it.trim() }.takeIf { it.size == count && it.all(String::isNotEmpty) }

    /** All but the installed programs, which take longer ([installed]). */
    suspend fun state(container: Container): WindowsState = blocking {
        WindowsState(
            settings = linesOf(container, "settings").filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=').trim() },
            programs = linesOf(container, "programs").mapNotNull { line -> fields(line, 3)?.let { StartProgram(it[0], it[1], it[2]) } }.sortedBy { it.name.lowercase() },
            drives = linesOf(container, "drives").mapNotNull { line -> fields(line, 2)?.let { Drive(it[0], it[1], placeOf(it[1], container)) } },
            parts = linesOf(container, "parts").mapNotNull { line -> fields(line, 2)?.let { it[0] to (it[1] == "yes") } }.toMap(),
        )
    }

    private fun placeOf(folder: String, container: Container) = if ("$folder/".startsWith("${container.home}/")) folder.removePrefix(container.home).trim('/') else null

    private fun installedNow(container: Container) =
        linesOf(container, "list").mapNotNull { line -> fields(line, 2)?.let { WindowsProgram(it[0], it[1]) } }.sortedBy { it.name.lowercase() }

    suspend fun installed(container: Container): List<WindowsProgram> = blocking { installedNow(container) }

    /** The programs that asked Windows to start them with the computer, and whether they may. Blocks. */
    fun starters(container: Container): Map<String, Boolean> = linesOf(container, "starters").mapNotNull { line -> fields(line, 2)?.let { it[0] to (it[1] == "yes") } }.toMap()

    fun setStarter(container: Container, name: String, isOn: Boolean) = linesOf(container, "starter", name, if (isOn) "yes" else "no")

    /** Starts those that may, as Windows does when a person signs in. Does not wait for them. */
    fun begin(container: Container) = Containers.open(container.name, listOf(TOOL, "begin"))

    suspend fun set(container: Container, key: String, value: String) = blocking { setNow(container, key, value) }

    private fun setNow(container: Container, key: String, value: String) {
        // The words of a language are made by the system's own tool, as root.
        if ((key == "language" || key == "codepage") && value != "auto") linesOf(container, "locale", value, isRoot = true)
        linesOf(container, "set", key, value).firstOrNull { it.startsWith("$TOOL:") }?.let { throw IOException(it) }
    }

    suspend fun setVersion(container: Container, file: String, version: String) = blocking { linesOf(container, "version", file, version) }

    /** Without [folder] the letter goes. */
    suspend fun setDrive(container: Container, letter: String, folder: String?) = blocking { linesOf(container, "drive", letter, folder.orEmpty()) }

    suspend fun stop(container: Container) = blocking { linesOf(container, "stop") }

    suspend fun erase(container: Container) = blocking { linesOf(container, "erase") }

    /** Each opens its own window and is not waited for. */
    suspend fun open(container: Container, vararg words: String) = blocking { Containers.open(container.name, listOf(TOOL, *words)) }

    /** What "same as the system" stands for, as barq-windows has it. Blocks. */
    fun tellSystem(context: Context, container: Container, look: SystemLook = SystemLook.of(context)) {
        val now = linesOf(container, "settings").associate { it.substringBefore('=') to it.substringAfter('=').trim() }
        val new = look.settings.filter { (key, value) -> now[key] != value }
        if (new.isNotEmpty()) linesOf(container, "system", *new.map { (key, value) -> "$key=$value" }.toTypedArray())
    }
}

/** What the programs in the container cannot see by themselves: the scale of the screen in percent, dark or light, the color that the person chose, and the shape of numbers. */
data class SystemLook(val scale: Int, val isDark: Boolean, val accent: Int, val digits: String) {
    val settings get() = mapOf(
        "system-scale" to scale.toString(), "system-dark" to if (isDark) "1" else "0", "system-accent" to "%06x".format(Locale.ROOT, accent and 0xffffff), "system-digits" to digits,
    )

    companion object {
        /** [news] comes from the part of the system that knows it first; this app may not have been told yet. */
        fun of(context: Context, news: Intent? = null): SystemLook {
            val configuration = context.resources.configuration
            val isDark = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val density = news?.getIntExtra("density", 0)?.takeIf { it > 0 } ?: context.resources.displayMetrics.densityDpi
            return SystemLook(
                scale = (density * 100 / 160).coerceIn(75, 400),
                isDark = news?.getBooleanExtra("dark", isDark) ?: isDark,
                accent = news?.getIntExtra("accent", 0)?.takeIf { it != 0 } ?: context.getColor(android.R.color.system_accent1_600),
                digits = Digits.chosen(Digits.language(context)),
            )
        }

        /** To the Windows and Mac programs, when they are turned on and the container runs. When it starts they look for themselves. Blocks. */
        fun tell(context: Context, look: SystemLook) {
            val told = context.getSharedPreferences("look", Context.MODE_PRIVATE)
            if (told.getString("told", null) == look.toString()) return
            Setup.look(context)
            val container = Setup.container()?.takeIf { it.isRunning } ?: return
            if (Setup.states.value[Part.WINDOWS]?.opensPrograms == true) Windows.tellSystem(context, container, look)
            if (Setup.states.value[Part.MAC]?.opensPrograms == true) tellMac(container, look)
            told.edit().putString("told", look.toString()).apply()
        }

        /** Mac programs read it when they start. Blocks. */
        fun tellMac(container: Container, look: SystemLook) =
            Containers.run(container.name, listOf("barq-mac", "system") + look.settings.map { (key, value) -> "$key=$value" }) {}
    }
}
