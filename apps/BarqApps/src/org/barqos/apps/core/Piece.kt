package org.barqos.apps.core

import java.io.EOFException
import java.io.InputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * A piece of a packed (deflated) file that can be unpacked without what is before it. [from] and [to] say where it is in the packed
 * file, and [start] where its content begins in the unpacked one. At the beginning of a piece some bytes come out wrong, as they
 * repeat others that are not there; those from [first] to [end] are right.
 */
data class Piece(val from: Long, val to: Long, val start: Long, val first: Long, val end: Long) {
    val size get() = to - from

    /** Gives the right bytes of the piece to [onBytes], in order. */
    fun unpack(packed: InputStream, onBytes: (ByteArray, Int, Int) -> Unit) {
        val inflater = Inflater(true).apply { setDictionary(ByteArray(WINDOW)) }
        try {
            val stream = InflaterInputStream(packed, inflater, BUFFER)
            val buffer = ByteArray(BUFFER)
            var at = start
            while (at < end) {
                val count = stream.read(buffer, 0, minOf(BUFFER.toLong(), end - at).toInt())
                if (count < 0) throw EOFException("$at of $end")
                val skip = (first - at).coerceIn(0, count.toLong()).toInt()
                if (count > skip) onBytes(buffer, skip, count - skip)
                at += count
            }
        } finally {
            inflater.end()
        }
    }

    private companion object {
        const val WINDOW = 32 * 1024
        const val BUFFER = 256 * 1024
    }
}
