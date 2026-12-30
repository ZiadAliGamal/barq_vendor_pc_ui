package org.barqos.apps

import android.content.Context
import androidx.annotation.StringRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.barqos.apps.core.Share
import org.barqos.apps.core.Shares

/** A program of Ubuntu that many people want: its name, its packages, and what it is for. */
data class Program(val name: String, val packages: String, @StringRes val about: Int) {
    /** The package that says whether it is installed. */
    val main get() = packages.substringBefore(' ')

    companion object {
        val POPULAR = listOf(
            // Not of Ubuntu's own store: Google's, for the protected films that no program for Windows or Mac can show here (packages.sh).
            Program("Google Chrome", "google-chrome-stable", R.string.about_chrome),
            Program("LibreOffice", "libreoffice libreoffice-gtk3 libreoffice-l10n-ar", R.string.about_libreoffice),
            Program("GIMP", "gimp", R.string.about_gimp),
            Program("VLC", "vlc", R.string.about_vlc),
            Program("Inkscape", "inkscape", R.string.about_inkscape),
            Program("Krita", "krita", R.string.about_krita),
            Program("Kdenlive", "kdenlive", R.string.about_kdenlive),
            Program("Audacity", "audacity", R.string.about_audacity),
            Program("Blender", "blender", R.string.about_blender),
            Program("OBS Studio", "obs-studio", R.string.about_obs),
            Program("qBittorrent", "qbittorrent", R.string.about_qbittorrent),
            Program("FileZilla", "filezilla", R.string.about_filezilla),
            Program("Geany", "geany", R.string.about_geany),
        )
    }
}

/** A package that a search found. */
data class Found(val name: String, val about: String)

/** What is installed in the container, and the work on it. */
object Programs {
    private val NAME = Regex("[a-z0-9][a-z0-9+.-]+")

    private suspend fun <T> blocking(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun linesOf(container: Container, words: List<String>, values: Map<String, String> = emptyMap(), isRoot: Boolean = false): List<String> =
        buildList { Containers.run(container.name, words, values, isRoot) { add(it) } }

    /** Which of [names] are installed. */
    suspend fun installed(container: Container, names: List<String>): Set<String> = blocking {
        linesOf(container, listOf("dpkg-query", "-W", "-f=\${Package} \${db:Status-Status}\\n") + names)
            .filter { it.endsWith(" installed") }.map { it.substringBefore(' ') }.toSet()
    }

    /** Packages with [text] in their name or description, those that are called so first. */
    suspend fun search(container: Container, text: String): List<Found> = blocking {
        val words = text.lowercase().replace(Regex("[^a-z0-9+. -]"), " ").trim().split(Regex("\\s+")).filter { it.length > 1 }
        if (words.isEmpty()) return@blocking emptyList()
        val found = linesOf(container, listOf("apt-cache", "search", "--") + words.map(Regex::escapeForApt))
            .mapNotNull { line -> line.split(" - ", limit = 2).takeIf { it.size == 2 && NAME.matches(it[0]) }?.let { Found(it[0], it[1]) } }
        val name = words.joinToString("-")
        found.sortedWith(compareBy({ it.name != name }, { !it.name.startsWith(words[0]) }, { words[0] !in it.name }, { it.name.length }, { it.name })).take(MAX_FOUND)
    }

    /** [onPart] gets how much of it is done, 0 to 1. */
    suspend fun change(context: Context, container: Container, packages: String, isInstall: Boolean, onPart: (Float) -> Unit) = blocking {
        require(packages.split(' ').all(NAME::matches))
        // Taking out loads nothing.
        val shares = Shares(Setup.sharesOf(context, "packages").map { if (isInstall) it else Share(it.name, 0, it.work) })
        val values = mapOf("ACTION" to if (isInstall) "install" else "remove", "NAMES" to packages)
        Setup.script(context, container, "packages", values) { onPart(shares.take(it)) }
        if (Browser.concerns(packages)) Browser.changed(context, isInstall)
    }

    /** What a .deb says about itself: package, version, size and description. Null when it is none. */
    suspend fun describe(container: Container, path: String): Map<String, String>? = blocking {
        val fields = linesOf(container, listOf("dpkg-deb", "--showformat=\${Package}\\n\${Version}\\n\${Installed-Size}\\n\${binary:Summary}\\n", "--show", path))
        fields.takeIf { it.size >= 4 && NAME.matches(it[0]) }?.let { mapOf("package" to it[0], "version" to it[1], "size" to it[2], "about" to it[3]) }
    }

    /** [script] is the one of assets/ for this kind of file: deb or appimage. */
    suspend fun installFile(context: Context, container: Container, script: String, path: String, onPart: (Float) -> Unit) = blocking {
        val shares = Shares(Setup.sharesOf(context, script))
        Setup.script(context, container, script, mapOf("FILE" to path)) { onPart(shares.take(it)) }
    }

    private const val MAX_FOUND = 40
}

/** apt-cache takes regular expressions: a dot or a plus in a name stands for itself. */
private fun Regex.Companion.escapeForApt(word: String) = word.replace(Regex("[.+]")) { "\\" + it.value }
