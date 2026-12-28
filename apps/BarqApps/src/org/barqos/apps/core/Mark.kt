package org.barqos.apps.core

/**
 * What a setup has finished, as one line of text: "WINDOWS ubuntu 834129776 1766890000". [version] is that of its script. [created] is when the
 * container was made: another one that gets the same name later has nothing of it. Older lines do not say it, and those of Ubuntu itself
 * said no version.
 */
data class Mark(val part: String, val container: String, val version: Int, val created: Long?) {
    fun isOf(part: String, container: String, created: Long) = part == this.part && container == this.container && (this.created == null || this.created == created)

    override fun toString() = listOfNotNull(part, container, version, created).joinToString(" ")

    companion object {
        fun read(line: String): Mark? {
            val words = line.split(' ')
            if (words.size !in 2..4) return null
            return Mark(words[0], words[1], (words.getOrElse(2) { "0" }).toIntOrNull() ?: return null, words.getOrNull(3)?.let { it.toLongOrNull() ?: return null })
        }
    }
}
