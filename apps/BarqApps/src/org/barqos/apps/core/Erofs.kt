package org.barqos.apps.core

import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Of an EROFS image of which only some files came along, the rest being empty: gives it a new root folder with just those files, so
 * that the system's own fsck.erofs, which walks from the root, takes them out. The files are known by their number in the image.
 */
object Erofs {
    private const val BLOCK = 4096
    private const val SUPERBLOCK = 1024L
    private const val FEATURES = 8L
    private const val ROOT = 14L

    /** The second block, which the new folder takes. Files are counted in steps of 32 bytes. */
    private const val NUMBER = BLOCK / 32

    fun setRoot(image: RandomAccessFile, files: Map<String, Long>) {
        val folder = folder(files)
        image.seek(BLOCK.toLong())
        image.write(folder.copyOf(BLOCK))
        // The first feature is a checksum of the first block, which is about to change.
        image.seek(SUPERBLOCK + FEATURES)
        val features = image.read()
        image.seek(SUPERBLOCK + FEATURES)
        image.write(features and 1.inv())
        image.seek(SUPERBLOCK + ROOT)
        image.write(byteArrayOf(NUMBER.toByte(), (NUMBER shr 8).toByte()))
    }

    /** A folder with its content right behind it: entries of 12 bytes in the order of their names, then the names. */
    fun folder(files: Map<String, Long>): ByteArray {
        val entries = listOf(Triple(".", NUMBER.toLong(), FOLDER), Triple("..", NUMBER.toLong(), FOLDER)) + files.toSortedMap().map { Triple(it.key, it.value, FILE) }
        val names = entries.joinToString("") { it.first }.toByteArray()
        val size = entries.size * ENTRY + names.size
        require(size <= BLOCK - INODE) { "too many files" }
        return ByteBuffer.allocate(INODE + size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(INLINE).putShort(0).putShort(MODE).putShort(2).putInt(size).putInt(0).putInt(0).putInt(1).putInt(0).putInt(0)
            var at = entries.size * ENTRY
            for ((name, number, kind) in entries) {
                putLong(number).putShort(at.toShort()).put(kind).put(0)
                at += name.toByteArray().size
            }
            put(names)
        }.array()
    }

    private const val INODE = 32
    private const val ENTRY = 12
    private const val INLINE: Short = 4
    private const val MODE = 0b0100_000_111_101_101.toShort()
    private const val FILE: Byte = 1
    private const val FOLDER: Byte = 2
}
