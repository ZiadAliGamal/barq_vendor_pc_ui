package org.barqos.apps.core

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Writes a tar as an add-on's image is made from: files and folders of the system with the label that SELinux knows them by, and
 * "whiteouts", which hide what the system has at a path. Folders come by themselves.
 */
class Tar(private val out: OutputStream) {
    private val folders = mutableSetOf<String>()

    init {
        entry(".", '5', 0, 0b111_101_101, "u:object_r:rootfs:s0")
    }

    fun file(path: String, size: Long, content: InputStream, isProgram: Boolean = false, label: String = LABEL) {
        parents(path)
        entry(path, '0', size, if (isProgram) 0b111_101_101 else 0b110_100_100, label)
        val copied = content.copyTo(out)
        check(copied == size) { "$path: $copied of $size bytes" }
        out.write(ByteArray(((BLOCK - size % BLOCK) % BLOCK).toInt()))
    }

    fun file(path: String, content: ByteArray, isProgram: Boolean = false, label: String = LABEL) =
        file(path, content.size.toLong(), content.inputStream(), isProgram, label)

    fun hide(path: String) {
        parents(path)
        // A character device 0/0: overlayfs' sign for "nothing here".
        entry(path, '3', 0, 0)
    }

    fun finish() {
        out.write(ByteArray(2 * BLOCK))
        out.flush()
    }

    private fun parents(path: String) {
        val parts = path.split('/').dropLast(1)
        for (count in 1..parts.size) {
            val folder = parts.take(count).joinToString("/")
            if (folders.add(folder)) entry(folder, '5', 0, 0b111_101_101)
        }
    }

    private fun entry(path: String, type: Char, size: Long, mode: Int, label: String = LABEL) {
        // The label and the whole path go in front, as an entry of its own (pax): the old header has room for 100 letters.
        val more = record("path", path) + record("SCHILY.xattr.security.selinux", label)
        header("PaxHeaders/x", 'x', more.size.toLong(), 0b110_100_100)
        out.write(more)
        out.write(ByteArray((BLOCK - more.size % BLOCK) % BLOCK))
        header(path.takeLast(NAME), type, size, mode)
    }

    private fun header(name: String, type: Char, size: Long, mode: Int) {
        val block = ByteArray(BLOCK)
        fun put(at: Int, text: String) = text.toByteArray().copyInto(block, at)
        fun number(at: Int, length: Int, value: Long) = put(at, value.toString(8).padStart(length - 1, '0'))
        put(0, name)
        number(100, 8, mode.toLong())
        number(108, 8, 0)
        number(116, 8, 0)
        number(124, 12, size)
        number(136, 12, TIME)
        put(148, "        ")
        block[156] = type.code.toByte()
        put(257, "ustar\u000000")
        number(329, 8, 0)
        number(337, 8, 0)
        put(148, block.sumOf { it.toInt() and 0xff }.toString(8).padStart(6, '0') + "\u0000 ")
        out.write(block)
    }

    /** "LENGTH KEY=VALUE\n", where LENGTH counts itself too. */
    private fun record(key: String, value: String): ByteArray {
        val rest = " $key=$value\n".toByteArray()
        var length = rest.size + 1
        while (length != rest.size + length.toString().length) length = rest.size + length.toString().length
        return ByteArrayOutputStream().apply { write(length.toString().toByteArray()); write(rest) }.toByteArray()
    }

    companion object {
        const val LABEL = "u:object_r:system_file:s0"
        private const val BLOCK = 512
        private const val NAME = 100

        /** 2009, as the system's own files. */
        private const val TIME = 1_230_768_000L
    }
}
