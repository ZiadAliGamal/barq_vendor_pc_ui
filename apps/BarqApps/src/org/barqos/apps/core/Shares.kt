package org.barqos.apps.core

/** One thing that a setup does: the megabytes that it downloads, and its work after that, in what a usual connection loads meanwhile. */
data class Share(val name: String, val download: Int, val work: Int)

/** How far a setup is, as one number for all of it, from 0 to 1. It never goes back. */
class Shares(private val all: List<Share>) {
    private val total = all.sumOf { it.download + it.work }.toFloat()
    private var before = 0
    private var now: Share? = null

    var done = 0f
        private set

    /** The next one begins. What was before it and had nothing to do is done as well. */
    fun begin(name: String): Float {
        val at = all.indexOfFirst { it.name == name }
        if (at < 0) return done
        now = all[at]
        before = all.take(at).sumOf { it.download + it.work }
        return reach(0f)
    }

    /** [part] of the download has come, 0 to 1. */
    fun loaded(part: Float): Float = reach(part.coerceIn(0f, 1f) * (now?.download ?: 0))

    /** [part] of the work is done, 0 to 1. */
    fun worked(part: Float): Float = reach((now?.download ?: 0) + part.coerceIn(0f, 1f) * (now?.work ?: 0))

    /** What a script says of itself while it runs. */
    fun take(line: Line): Float = when (line) {
        is Line.Next -> begin(line.share)
        is Line.Loaded -> loaded(line.part)
        is Line.Worked -> worked(line.part)
        else -> done
    }

    private fun reach(units: Float): Float {
        done = maxOf(done, ((before + units) / total).coerceIn(0f, 1f))
        return done
    }

    companion object {
        private val TABLE = Regex("^shares '([^']*)'", RegexOption.MULTILINE)

        /** The table that a script of assets/ has of itself: NAME DOWNLOAD WORK on each line. */
        fun of(script: String): List<Share> = TABLE.find(script)?.groupValues?.get(1).orEmpty().lines().filter { it.isNotBlank() }.map { line ->
            val (name, download, work) = line.trim().split(Regex("\\s+"))
            Share(name, download.toInt(), work.toInt())
        }
    }
}
