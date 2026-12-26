package org.barqos.apps.core

/** What opens when a person signs in, in the order they chose, and as text for the settings of the app: a line each. */
object StartupList {
    /** [label] is for the case that the app is gone; [isHidden] puts its window away as soon as it is there. */
    data class Entry(val id: String, val label: String, val isHidden: Boolean = false, val isOn: Boolean = true)

    fun of(text: String): List<Entry> = text.lines().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size != 4 || parts[2].isEmpty()) null else Entry(parts[2], parts[3], isHidden = parts[1] == "1", isOn = parts[0] == "1")
    }.distinctBy { it.id }

    fun text(list: List<Entry>): String = list.joinToString("\n") {
        listOf(if (it.isOn) "1" else "0", if (it.isHidden) "1" else "0", plain(it.id), plain(it.label)).joinToString("\t")
    }

    private fun plain(text: String) = text.replace(Regex("[\t\n\r]"), " ")
}
