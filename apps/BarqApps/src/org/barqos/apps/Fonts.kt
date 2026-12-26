package org.barqos.apps

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.barqos.apps.core.Share
import org.barqos.apps.core.Shares

/** A font file that the person added, and what it calls itself. */
data class OwnFont(val file: String, val name: String)

/** [isHere] says that the disks of this computer have a Windows whose fonts could come along. */
data class FontsState(val hasMicrosoft: Boolean, val hasWindows: Boolean, val isHere: Boolean, val own: List<OwnFont>)

/** Fonts for the programs of Ubuntu, Windows and Mac: one folder in the container that all of them look into (assets/fonts.sh). */
object Fonts {
    private const val PLACE = "/usr/local/share/fonts/barq"

    /** What is there, a line each. Drives of the computer are in /media, also the partition of a Windows beside Barq OS. */
    private const val LOOK = "cd $PLACE 2>/dev/null; [ -e microsoft/arial.ttf ] && echo @microsoft; ls windows/*.tt? >/dev/null 2>&1 && echo @windows; " +
        "for f in /media/*/[Ww][Ii][Nn][Dd][Oo][Ww][Ss]/[Ff]onts/arial.ttf; do [ -e \"\$f\" ] && echo @here; done; " +
        "[ -d own ] && fc-scan --format '@own\\t%{file}\\t%{fullname[0]}\\n' own"

    suspend fun state(container: Container): FontsState = withContext(Dispatchers.IO) {
        val lines = buildList { Containers.run(container.name, listOf("sh", "-c", LOOK)) { add(it) } }
        val own = lines.map { it.split('\t') }.filter { it.size == 3 && it[0] == "@own" }.map { OwnFont(it[1].substringAfterLast('/'), it[2].trim()) }
        FontsState("@microsoft" in lines, "@windows" in lines, "@here" in lines, own.distinctBy { it.file }.sortedBy { it.name.lowercase() })
    }

    /** [action] and [values] as assets/fonts.sh takes them. */
    suspend fun change(context: Context, container: Container, action: String, values: Map<String, String> = emptyMap(), onPart: (Float) -> Unit) = withContext(Dispatchers.IO) {
        // Only Microsoft's have to be loaded.
        val shares = Shares(Setup.sharesOf(context, "fonts").map { if (action == "microsoft") it else Share(it.name, 0, it.work) })
        Setup.script(context, container, "fonts", mapOf("ACTION" to action) + values) { onPart(shares.take(it)) }
    }
}
