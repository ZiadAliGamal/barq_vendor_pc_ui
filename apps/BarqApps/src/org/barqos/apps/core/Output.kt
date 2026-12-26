package org.barqos.apps.core

/** What a script in assets/ says while it runs (assets/common.sh). */
sealed interface Line {
    /** A part begins that the person reads about: "@step packages". */
    data class Step(val name: String) : Line

    /** The next one of its shares begins (Shares.kt): "@share wine-mono.tar.xz". */
    data class Next(val share: String) : Line

    /** How much of a download has come, 0 to 1. */
    data class Loaded(val part: Float) : Line

    /** How much of the work after it is done, 0 to 1: apt says it of packages, "@part 0.42" of other things. */
    data class Worked(val part: Float) : Line

    data class Failed(val reason: String) : Line

    data object Done : Line

    companion object {
        // apt's status lines: "dlstatus:3:41.2:Retrieving file 3 of 9 (2s remaining)", "pmstatus:libc6:12.5:Unpacking libc6".
        private val APT = Regex("^(dl|pm)status:[^:]*:([0-9.]+):.*")

        /** Null for everything that is not meant for the app. */
        fun of(text: String): Line? {
            val line = text.trim()
            APT.matchEntire(line)?.let { match ->
                val part = match.groupValues[2].toFloatOrNull()?.div(100) ?: return null
                return if (match.groupValues[1] == "dl") Loaded(part) else Worked(part)
            }
            return when {
                line == "@done" -> Done
                line.startsWith("@step ") -> Step(line.removePrefix("@step "))
                line.startsWith("@share ") -> Next(line.removePrefix("@share "))
                line.startsWith("@part ") -> line.removePrefix("@part ").toFloatOrNull()?.let(::Worked)
                line.startsWith("@fail ") -> Failed(line.removePrefix("@fail "))
                else -> null
            }
        }
    }
}

/** Cuts what a terminal sends into lines, however it arrives. */
class LineReader(private val onLine: (String) -> Unit) {
    private val rest = java.io.ByteArrayOutputStream()

    fun add(bytes: ByteArray, count: Int) {
        for (i in 0 until count) {
            if (bytes[i] == '\n'.code.toByte()) finish() else rest.write(bytes[i].toInt())
        }
    }

    fun finish() {
        if (rest.size() > 0) onLine(rest.toString(Charsets.UTF_8.name()).trimEnd('\r'))
        rest.reset()
    }
}
