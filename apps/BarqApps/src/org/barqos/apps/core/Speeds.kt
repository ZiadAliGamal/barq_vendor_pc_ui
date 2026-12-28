package org.barqos.apps.core

import kotlin.math.exp
import kotlin.math.ln

/** The systems whose programs run on this computer, in the order of the page. */
enum class Host { ANDROID, ARM, UBUNTU, WINDOWS, MAC }

/**
 * What barq-speed (speed/) measures, by its names. [isWork] is what a program does while one works or plays with it, and counts for
 * the result of all together.
 */
enum class Measure(val isWork: Boolean = true) { SINGLE, MULTI, MEMORY, VIDEO, GRAPHICS, FILES(false), START(false) }

/** What a program can do in a system: "slow" is without the graphics card. */
enum class Answer { YES, SLOW, NO }

/** What one system reached. */
data class Speeds(val speeds: Map<Measure, Float> = emptyMap(), val works: Map<String, Answer> = emptyMap()) {
    /** With what a line of barq-speed says: "@single 812.4", "@sound yes". */
    fun with(line: String): Speeds {
        val (word, value) = line.trim().removePrefix("@").split(' ').takeIf { line.startsWith("@") && it.size == 2 } ?: return this
        // Some words are both: "@files yes" is whether a program gets at the person's files, "@files 1.2" how fast it is with files.
        Answer.entries.firstOrNull { it.name.lowercase() == value }?.let { return copy(works = works + (word to it)) }
        val measure = Measure.entries.firstOrNull { it.name.lowercase() == word } ?: return this
        return value.toFloatOrNull()?.takeIf { it > 0 && it.isFinite() }?.let { copy(speeds = speeds + (measure to it)) } ?: this
    }

    /** How fast [measure] is here beside [other]: 1 is the same. Null when one of them has not measured it. */
    fun beside(other: Speeds, measure: Measure): Float? {
        val mine = speeds[measure] ?: return null
        return mine / (other.speeds[measure] ?: return null)
    }

    /**
     * All kinds of work together: their geometric mean, in which half as fast in one and twice in another make up for each other. Null when
     * this one lacks something that the other has: without the graphics, say, it would look better than it is.
     */
    fun beside(other: Speeds): Float? {
        val all = Measure.entries.filter { it.isWork && it in other.speeds }
        val parts = all.mapNotNull { beside(other, it) }
        return if (parts.size < 3 || parts.size < all.size) null else exp(parts.sumOf { ln(it.toDouble()) } / parts.size).toFloat()
    }

    fun lines(): List<String> = speeds.map { (measure, value) -> "@${measure.name.lowercase()} $value" } + works.map { (word, answer) -> "@$word ${answer.name.lowercase()}" }
}

/** All systems in one text, which is kept until the next time. */
object SpeedsText {
    fun of(all: Map<Host, Speeds>): String = all.entries.joinToString("\n") { (host, its) -> (listOf(host.name) + its.lines()).joinToString("\n") }

    fun read(text: String): Map<Host, Speeds> {
        val all = mutableMapOf<Host, Speeds>()
        var host: Host? = null
        for (line in text.lines()) {
            Host.entries.firstOrNull { it.name == line }?.let { host = it; all[it] = Speeds() } ?: host?.let { all[it] = all.getValue(it).with(line) }
        }
        return all
    }
}
