package org.barqos.apps

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.system.Os
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread
import org.barqos.apps.core.Piece
import org.barqos.apps.core.Share
import org.barqos.apps.core.Shares
import org.barqos.apps.core.Tar
import org.json.JSONObject

/**
 * Something that lies over the system and that Barq OS may not carry itself: this computer fetches it from its makers and makes an
 * image of it, which the install service (Installer.kt) adds. Updates of the system keep it; taking it out brings back what was there.
 *
 * [words] is what its steps in strings.xml begin with, [imageSize] about the size of the image that comes out.
 */
abstract class AddOn(private val name: String, private val title: String, private val version: String, private val words: String, private val imageSize: Long) {
    /** What there is to do (core/Shares.kt): "pieces" is the download, the others come in the order of [add]. */
    protected abstract val shares: List<Share>

    /** Downloads into [Job.folder]. */
    protected abstract fun fetch(job: Job, onPart: (Float) -> Unit)

    /** Makes the files out of what came. */
    protected abstract fun takeOut(job: Job, onPart: (Float) -> Unit)

    /** How much [fill] will write, and that itself. */
    protected abstract fun size(job: Job): Long

    protected abstract fun fill(job: Job, tar: Tar)

    class Job(val context: Context, val folder: File, val stopper: Containers.Stopper)

    /** There while it lies over the running system. */
    private val mark = File("/system/product/etc/pc-addons/$name")

    fun look(): State {
        val isThere = mark.isDirectory
        val isListed = runCatching { name in Installer.addons() }.onFailure { Log.i(TAG, "add-ons: $it") }.getOrDefault(isThere)
        return if (isListed != isThere) State.Restart(isOn = isListed) else if (isThere) State.On else State.Off
    }

    /** Everything up to the restart. [onStep] gets the name of what it does, and how much of all is done. Blocks. */
    fun add(context: Context, stopper: Containers.Stopper, onStep: (String, Float) -> Unit) {
        // Nothing can lie over a system that runs from the USB drive.
        runCatching { Installer.addons() }.onFailure { throw if ((it as? Refused)?.code == "not_installed") SetupFailure("live") else it }
        val job = Job(context, File(context.cacheDir, words).apply { deleteRecursively(); mkdirs() }, stopper)
        val all = Shares(shares)
        fun <T> doing(step: String, share: String, work: ((Float) -> Unit) -> T): T {
            onStep("${words}_$step", all.begin(share))
            return work { onStep("${words}_$step", if (share == "pieces") all.loaded(it) else all.worked(it)) }
        }
        try {
            doing("download", "pieces") { fetch(job, it) }
            doing("make", "files") { takeOut(job, it) }
            val image = doing("make", "image") { makeImage(job, it) }
            val zip = File(job.folder, "$name.zip")
            doing("make", "zip") { pack(image, zip, it) }
            image.delete()
            doing("add", "system") { onPart ->
                ParcelFileDescriptor.open(zip, ParcelFileDescriptor.MODE_READ_ONLY).use { Installer.add(it.fileDescriptor, Locale.getDefault().toLanguageTag(), onPart) }
            }
        } finally {
            job.folder.deleteRecursively()
        }
    }

    fun remove() = Installer.remove(name)

    // ---- the image ----

    /** An EROFS image: compressed, and read-only by its nature. */
    private fun makeImage(job: Job, onPart: (Float) -> Unit): File {
        val image = File(job.folder, "addon.img")
        // It puts all files behind each other first, and what it makes of them behind those: its room on the disk says how far it is.
        val way = size(job) + imageSize
        val watcher = thread {
            runCatching {
                while (true) {
                    Thread.sleep(WATCH_MS)
                    if (image.exists()) onPart(Os.stat(image.path).st_blocks * BLOCK / way)
                }
            }
        }
        try {
            run(job, "/system/bin/mkfs.erofs", "-zlz4hc,9", "-C65536", "--tar=f", image.path).use { pipe ->
                val tar = Tar(pipe.buffered(256 * 1024))
                fill(job, tar)
                tar.file("system/product/etc/pc-addons/$name/addon.json", manifest().toByteArray())
                tar.finish()
            }
        } finally {
            watcher.interrupt()
            watcher.join()
        }
        return image
    }

    private fun manifest() = JSONObject(mapOf("format" to 1, "name" to name, "title" to title, "android" to 17, "arch" to "x86_64", "version" to version)).toString()

    /** The add-on as the install service takes it: both files as they are, not compressed. */
    private fun pack(image: File, zip: File, onPart: (Float) -> Unit) {
        // Once for its checksum, which has to stand before it, and once into the file.
        val way = 2f * image.length()
        var done = 0L
        fun each(use: (ByteArray, Int) -> Unit) = image.inputStream().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val count = input.read(buffer).takeIf { it > 0 } ?: break
                use(buffer, count)
                done += count
                onPart(done / way)
            }
        }
        ZipOutputStream(zip.outputStream().buffered(256 * 1024)).use { out ->
            out.setMethod(ZipOutputStream.STORED)
            val crc = CRC32()
            each { bytes, count -> crc.update(bytes, 0, count) }
            fun entry(name: String, length: Long, sum: Long) = out.putNextEntry(ZipEntry(name).apply { size = length; compressedSize = length; this.crc = sum })
            entry("addon.img", image.length(), crc.value)
            each { bytes, count -> out.write(bytes, 0, count) }
            val json = manifest().toByteArray()
            entry("addon.json", json.size.toLong(), CRC32().apply { update(json) }.value)
            out.write(json)
        }
    }

    // ---- what they need for it ----

    /**
     * Pieces of a packed file at [url], unpacked, into images that are otherwise empty and take no room for that. Each image is a
     * part of the unpacked file, given by where it begins. [onBytes] gets how many bytes came.
     */
    protected fun download(job: Job, url: String, pieces: List<Piece>, images: Map<File, LongRange>, onBytes: (Long) -> Unit) {
        val open = images.map { (file, place) -> place to RandomAccessFile(file, "rw").apply { setLength(place.last + 1 - place.first) } }
        try {
            var before = 0L
            for (piece in pieces) {
                val (place, image) = open.first { (place, _) -> piece.first in place && piece.end - 1 in place }
                image.seek(piece.first - place.first)
                Network.part(url, piece.from, piece.to, job.stopper, { onBytes(before + it) }) { packed -> piece.unpack(packed, image::write) }
                before += piece.size
            }
        } finally {
            open.forEach { (_, image) -> image.close() }
        }
    }

    /** Runs one of the system's programs; the result is its input, and closing that waits for a good end. */
    protected fun run(job: Job, vararg words: String): OutputStream {
        val log = File(job.folder, "log")
        val process = ProcessBuilder(*words).redirectErrorStream(true).redirectOutput(log).start()
        return object : java.io.FilterOutputStream(process.outputStream) {
            override fun write(bytes: ByteArray, at: Int, length: Int) = out.write(bytes, at, length)

            override fun close() {
                super.close()
                if (process.waitFor() != 0) throw IOException("${words[0]}: ${log.readText().takeLast(300)}")
            }
        }
    }

    protected fun sumOf(file: File): String = file.inputStream().use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        while (true) digest.update(buffer, 0, input.read(buffer).takeIf { it > 0 } ?: break)
        hex(digest.digest())
    }

    protected fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    companion object {
        private const val TAG = "BarqApps"
        private const val WATCH_MS = 300L
        private const val BLOCK = 512f

        fun of(part: Part): AddOn? = when (part) {
            Part.GOOGLE -> Google
            Part.ARM -> Arm
            else -> null
        }

        fun restart(context: Context) = context.getSystemService(PowerManager::class.java).reboot(null)
    }
}
