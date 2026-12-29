package org.barqos.apps.core

/** What lies beside an installer, and in folders there: Setup.exe looks for its Data1.bin and its Resources. */
object Neighbors {
    /** [path] counts from the installer's folder. */
    data class Entry(val id: String, val path: String, val isFolder: Boolean, val size: Long)

    /**
     * Everything in the folder with the id [folder], folders before what is in them. Null when it is more than [bytes] or [count]: such a
     * folder is no installer's own, as when that lies among all the other files of a drive. [list] gives what is right in a folder, with
     * its names as paths.
     */
    fun of(folder: String, bytes: Long, count: Int, list: (String) -> List<Entry>): List<Entry>? {
        val found = mutableListOf<Entry>()
        val open = ArrayDeque(listOf(folder to ""))
        var size = 0L
        while (open.isNotEmpty()) {
            val (id, at) = open.removeFirst()
            for (entry in list(id)) {
                val its = entry.copy(path = at + entry.path)
                size += its.size
                found += its
                if (size > bytes || found.size > count) return null
                if (its.isFolder) open.addLast(its.id to "${its.path}/")
            }
        }
        return found
    }
}
