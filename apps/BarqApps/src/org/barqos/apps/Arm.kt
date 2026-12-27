package org.barqos.apps

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import org.barqos.apps.core.Piece
import org.barqos.apps.core.Share
import org.barqos.apps.core.Tar
import org.barqos.apps.core.Untar
import org.json.JSONArray
import org.json.JSONObject

/**
 * The translators for apps made for ARM processors that Google (64-bit) and Intel (32-bit) made. Games run with them that do not with
 * the open one that Barq OS brings. Neither maker lets a system carry them, so this computer fetches them itself: 18 MB out of
 * Google's system images for the Android Emulator, and 36 MB of Intel's from a public collection.
 *
 * assets/arm.json says where in those files each part is, its checksum, and the bytes in which known bugs of Google's are mended.
 */
object Arm : AddOn("arm-apps", "ARM Translator", "37.2-14.0", "arm", 45_000_000L) {
    private const val LIBRARY = "u:object_r:system_lib_file:s0"
    private const val LINKER = "u:object_r:system_linker_config_file:s0"
    private const val CPU_LIST = "u:object_r:pc_arm_cpuinfo_exec:s0"
    private const val PAGE = 4096L

    override val shares = listOf(Share("pieces", 54, 0), Share("files", 0, 5), Share("image", 0, 15), Share("zip", 0, 2), Share("system", 0, 6))

    /** What the system reads its properties from in addition, when it is there (scripts/image/remaster.py of the main repository). */
    private const val PROPERTIES = "system/etc/barq/arm.prop"

    /** What the open translator starts with, which would do the same twice. */
    private const val HIDDEN = "system/etc/init/berberis.rc"

    /** Intel's under the names by which the 32-bit part of the system knows a translator. */
    private val TWICE = mapOf(
        "lib/libhoudini.so" to "lib/libndk_translation.so", "bin/houdini" to "bin/ndk_translation_program_runner_binfmt_misc",
    )

    private fun parts(job: Job) = JSONObject(job.context.assets.open("arm.json").use { it.readBytes().decodeToString() })

    private fun JSONArray.objects() = (0..<length()).map(::getJSONObject)

    private fun JSONArray.strings() = (0..<length()).map(::getString)

    private fun files(job: Job) = File(job.folder, "files")

    override fun fetch(job: Job, onPart: (Float) -> Unit) {
        val parts = parts(job)
        val images = parts.getJSONArray("images").objects()
        val archive = parts.getJSONObject("archive")
        val pieces = images.map { image ->
            val rows = image.getJSONArray("pieces")
            (0..<rows.length()).map { i -> rows.getJSONArray(i).let { Piece(it.getLong(0), it.getLong(1), it.getLong(2), it.getLong(3), it.getLong(4)) } }
        }
        val total = pieces.flatten().sumOf { it.size } + archive.getLong("size").toFloat()
        var before = 0L
        images.forEachIndexed { i, image ->
            val start = image.getLong("start")
            download(job, image.getString("url"), pieces[i], mapOf(File(job.folder, "$i.img") to (start..<pieces[i].maxOf { it.end }))) { onPart((before + it) / total) }
            before += pieces[i].sumOf { it.size }
        }
        unpack(job, archive) { onPart((before + it) / total) }
    }

    /** Intel's come packed together with others, which are behind them: it stops there. */
    private fun unpack(job: Job, archive: JSONObject, onBytes: (Long) -> Unit) {
        val folder = archive.getString("folder")
        val count = archive.getInt("files")
        val sums = sortedMapOf<String, String>()
        Network.whole(archive.getString("url"), job.stopper, onBytes) { packed ->
            Untar(GZIPInputStream(packed, 256 * 1024)).each { path, _, content ->
                val name = path.substringAfter('/').removePrefix(folder)
                if (name.startsWith("lib/arm/") || name in TWICE) {
                    val file = File(files(job), name)
                    file.parentFile?.mkdirs()
                    file.outputStream().use(content::copyTo)
                    sums[name] = sumOf(file)
                }
                sums.size < count
            }
        }
        val all = MessageDigest.getInstance("SHA-256").digest(sums.entries.joinToString("") { "${it.value}  ${it.key}\n" }.toByteArray())
        if (hex(all) != archive.getString("sum")) throw SetupFailure("damaged")
    }

    override fun takeOut(job: Job, onPart: (Float) -> Unit) {
        val images = parts(job).getJSONArray("images").objects()
        images.forEachIndexed { i, parts ->
            val image = File(job.folder, "$i.img")
            RandomAccessFile(image, "r").use { from ->
                val items = parts.getJSONArray("files").objects()
                items.forEachIndexed { n, item ->
                    takeOut(from, item, File(files(job), item.getString("path").removePrefix("system/")))
                    onPart((i + (n + 1f) / items.size) / images.size)
                }
            }
            image.delete()
        }
    }

    /** A file lies in the image in one or more places: its page, the image's page, and how many of them. Between them it is empty. */
    private fun takeOut(image: RandomAccessFile, item: JSONObject, file: File) {
        file.parentFile?.mkdirs()
        RandomAccessFile(file, "rw").use { out ->
            for (place in item.getString("places").split(' ')) {
                val (at, from, count) = place.split(':').map { it.toLong() * PAGE }
                val bytes = ByteArray(count.toInt())
                image.seek(from)
                image.readFully(bytes)
                out.seek(at)
                out.write(bytes)
            }
            out.setLength(item.getLong("size"))
        }
        if (sumOf(file) != item.getString("sum")) throw SetupFailure("damaged")
        val fixes = item.optJSONArray("fixes") ?: return
        RandomAccessFile(file, "rw").use { out ->
            for (fix in fixes.strings()) {
                val (at, _, new) = fix.split(':')
                out.seek(at.toLong())
                out.write(new.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
            }
        }
        if (sumOf(file) != item.getString("fixed")) throw SetupFailure("damaged")
    }

    private fun all(job: Job) = files(job).walkTopDown().filter { it.isFile }.map { it.relativeTo(files(job)).path to it }.sortedBy { it.first }

    override fun size(job: Job) = all(job).sumOf { it.second.length() }

    override fun fill(job: Job, tar: Tar) {
        fun put(name: String, file: File) {
            val label = if (name.startsWith("lib")) LIBRARY else if (name.startsWith("etc/ld.config")) LINKER else Tar.LABEL
            file.inputStream().use { tar.file("system/$name", file.length(), it, name.startsWith("bin/"), label) }
        }
        for ((name, file) in all(job)) {
            put(name, file)
            TWICE[name]?.let { put(it, file) }
        }
        fun ours(name: String) = job.context.assets.open(name).use { it.readBytes() }
        tar.file("system/system_ext/etc/init/pc-arm-cpuinfo.rc", ours("pc-arm-cpuinfo.rc"))
        tar.file("system/system_ext/bin/pc-arm-cpuinfo.sh", ours("pc-arm-cpuinfo.sh"), isProgram = true, label = CPU_LIST)
        tar.file(PROPERTIES, ours("arm.prop"))
        tar.hide(HIDDEN)
    }
}
