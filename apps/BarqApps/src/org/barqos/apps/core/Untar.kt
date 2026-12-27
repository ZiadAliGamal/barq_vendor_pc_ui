package org.barqos.apps.core

import java.io.EOFException
import java.io.InputStream

/** Reads a tar as it comes in, file by file. */
class Untar(private val input: InputStream) {
    /** What is left of the file that is being read, with what fills it up to a whole block. */
    private var left = 0L
    private var filling = 0L

    /** Its path and size go to [onFile] with its content; what that does not read is passed over. It ends when [onFile] says false, or at the end. */
    fun each(onFile: (String, Long, InputStream) -> Boolean) {
        var longer: String? = null
        while (true) {
            skip()
            val head = input.readNBytes(BLOCK)
            if (head.size < BLOCK || head.all { it == 0.toByte() }) return
            val size = text(head, 124, 12).trim().toLong(8)
            left = size
            filling = (BLOCK - size % BLOCK) % BLOCK
            when (head[156].toInt().toChar()) {
                // A path that is too long for the header stands in an entry of its own before it.
                'x' -> longer = PATH.find(Content().readBytes().decodeToString())?.groupValues?.get(1)
                '0', '\u0000' -> {
                    val folder = text(head, 345, 155)
                    val path = longer ?: (if (folder.isEmpty()) "" else "$folder/") + text(head, 0, 100)
                    longer = null
                    if (!onFile(path, size, Content())) return
                }
                else -> longer = null
            }
        }
    }

    private fun skip() {
        input.skipNBytes(left + filling)
        left = 0
        filling = 0
    }

    private fun text(head: ByteArray, at: Int, length: Int) = head.copyOfRange(at, at + length).takeWhile { it != 0.toByte() }.toByteArray().decodeToString()

    private inner class Content : InputStream() {
        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (left == 0L) return -1
            val count = input.read(buffer, offset, minOf(length.toLong(), left).toInt())
            if (count < 0) throw EOFException()
            left -= count
            return count
        }
    }

    private companion object {
        const val BLOCK = 512
        val PATH = Regex("(?:^|\n)\\d+ path=([^\n]*)\n")
    }
}
