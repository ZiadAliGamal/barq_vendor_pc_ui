package org.barqos.apps

import android.content.Context
import android.content.res.Configuration
import java.io.IOException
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
    val installed: List<WindowsProgram> = emptyList(),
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

    suspend fun state(container: Container): WindowsState = blocking {
        WindowsState(
            settings = linesOf(container, "settings").filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=').trim() },
            programs = linesOf(container, "programs").mapNotNull { line -> fields(line, 3)?.let { StartProgram(it[0], it[1], it[2]) } }.sortedBy { it.name.lowercase() },
            installed = installedNow(container),
            drives = linesOf(container, "drives").mapNotNull { line -> fields(line, 2)?.let { Drive(it[0], it[1], placeOf(it[1], container)) } },
            parts = linesOf(container, "parts").mapNotNull { line -> fields(line, 2)?.let { it[0] to (it[1] == "yes") } }.toMap(),
        )
    }

    private fun placeOf(folder: String, container: Container) = if ("$folder/".startsWith("${container.home}/")) folder.removePrefix(container.home).trim('/') else null

    private fun installedNow(container: Container) =
        linesOf(container, "list").mapNotNull { line -> fields(line, 2)?.let { WindowsProgram(it[0], it[1]) } }.sortedBy { it.name.lowercase() }

    suspend fun installed(container: Container): List<WindowsProgram> = blocking { installedNow(container) }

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

    /** What "same as the system" stands for: the scale of the screen, and whether the look is dark. Blocks. */
    fun tellSystem(context: Context, container: Container) {
        val now = linesOf(container, "settings").associate { it.substringBefore('=') to it.substringAfter('=').trim() }
        val scale = (context.resources.displayMetrics.densityDpi * 100 / 160).coerceIn(75, 400).toString()
        val isDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val dark = if (isDark) "1" else "0"
        if (now["system-scale"] != scale) setNow(container, "system-scale", scale)
        if (now["system-dark"] != dark) setNow(container, "system-dark", dark)
    }
}
