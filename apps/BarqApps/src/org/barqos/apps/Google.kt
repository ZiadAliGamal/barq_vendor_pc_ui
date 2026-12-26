package org.barqos.apps

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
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
import org.barqos.apps.core.Erofs
import org.barqos.apps.core.Piece
import org.barqos.apps.core.Share
import org.barqos.apps.core.Shares
import org.barqos.apps.core.Tar
import org.json.JSONObject

/**
 * Google's services and the Play Store. Google does not let a system carry them, so the person adds them: this computer fetches
 * them from Google itself, out of its system image of Android 17 for PCs (the one for the Android Emulator, 2.2 GB, of which it takes
 * the 200 MB that they are in). They become an image that lies over the system (an add-on of the installer) and hides microG, whose
 * names they have. Updates of the system keep it, the Play Store keeps the apps up to date, and taking it out brings microG back.
 *
 * The parts of the set belong together: services of another Android version end at the start.
 */
object Google {
    private const val TAG = "BarqApps"
    private const val NAME = "google-apps"
    private const val VERSION = "17-26.11.36"
    private const val WATCH_MS = 300L
    private const val BLOCK = 512f
    private const val IMAGE = "https://dl.google.com/android/repository/sys-img/google_apis_playstore/x86_64-37.0_r08.zip"

    /** What there is to do (core/Shares.kt). */
    private val SHARES = listOf(Share("pieces", 199, 0), Share("files", 0, 12), Share("image", 0, 45), Share("zip", 0, 6), Share("system", 0, 12))

    /** About the size of the image that comes out of it: the way its making has to go. */
    private const val IMAGE_SIZE = 207_500_000L

    /** Where in that file the needed content is. */
    private val PIECES = listOf(
        Piece(658_959_765, 658_992_529, 894_730_356, 895_483_904, 895_488_000),
        Piece(664_988_313, 665_344_541, 902_661_245, 903_069_600, 903_104_218),
        Piece(667_860_596, 668_028_142, 906_282_383, 906_480_960, 906_485_056),
        Piece(670_345_953, 670_953_057, 909_443_636, 909_611_008, 910_163_968),
        Piece(775_340_088, 902_908_041, 1_040_402_351, 1_041_235_968, 1_186_766_848),
        Piece(1_597_462_903, 1_597_697_098, 1_990_332_646, 1_990_630_400, 1_990_634_496),
        Piece(1_662_616_928, 1_662_785_708, 2_070_596_755, 2_070_777_664, 2_070_785_856),
        Piece(1_714_723_691, 1_727_522_668, 2_124_084_709, 2_124_644_352, 2_138_655_168),
        Piece(1_870_481_778, 1_912_603_959, 2_313_335_854, 2_313_859_072, 2_366_432_736),
        Piece(1_996_780_246, 2_011_586_157, 2_471_994_108, 2_472_271_872, 2_489_827_328),
    )

    /** A partition of the image: where it begins, its size, and the files to take, each with its number and its SHA-256. */
    private class Partition(val name: String, val start: Long, val size: Long, val files: List<Item>)

    private class Item(path: String, val number: Long, val sum: String) {
        val place = "system/$path"

        /** Its name while it is on the way. */
        val name = path.substringAfterLast('/')
        val isPrivileged = Regex("[^/]+/priv-app/[^/]+/[^/]+\\.apk").matches(path)
    }

    private fun module(name: String) = "product/priv-app/PrebuiltGmsCore/app_chimera/m/PrebuiltGmsCoreVic_$name/PrebuiltGmsCoreVic_$name.apk"

    private val PARTITIONS = listOf(
        Partition("product", 1_041_235_968, 1_646_809_088, listOf(
            // Google Play services themselves, a module of the system since Android 17.
            Item("product/apex/com.google.android.gmssystem.prodvic.apex", 4_545_024, "3bad5bf5284ba95e2c73ffbf4462a0984a700e539a595d44f2b7d6ee720487c7"),
            Item(module("AdsDynamite"), 41_412_143, "5ab2537cac94ea8ad655745bf03ad3f74881a4a69cecf64f6bba4c7396e9fb37"),
            Item(module("CronetDynamite"), 45_098_496, "494beaa3ec6ce7fdba7b08e8d540007c11aed75fe9126d67b4a9edb8e8e5110a"),
            Item(module("DynamiteLoader"), 45_098_735, "acfc52d6c94051abc79a45d83e70413e4eaec37db4097c423adcb1d97a79748f"),
            Item(module("DynamiteModulesA"), 34_291_154, "8e4c0bdac10cfcb2227f074ec443889d54d0e3e01c9a88c4dd3982d2f305a05b"),
            Item(module("DynamiteModulesC"), 34_289_871, "f0e656613c0d4c2c60f11f462b4b4b0744da9b04701ef9098b94fdd06483087a"),
            Item(module("GoogleCertificates"), 34_067_407, "08b192312a3d12a597fa2e701fa164248b2a29c813ec85238d398797e56a20c6"),
            Item(module("MapsDynamite"), 34_294_222, "5ae741a28d64703405f5c574bf187f6774fb5b7021b303ca2698cb5a4a21cb82"),
            Item(module("MeasurementDynamite"), 34_289_230, "457442c7fb1cd7a3b4023433464abaf1a8e1843423c4a9579b5bfa25548bce2b"),
            Item("product/priv-app/Phonesky/Phonesky.apk", 41_410_560, "b554391a6642098cb52dd7b631048ea2642144c6156e7e422bed1e159bb4b03a"),
            Item("product/priv-app/PartnerSetupPrebuilt/PartnerSetupPrebuilt.apk", 34_293_072, "ec63420271d4d022e517d44b37a27196b87a0fea1c38c6f2db6a17718271daf3"),
            Item("product/etc/permissions/split-permissions-google.xml", 29_668_577, "73a160b4ec5ee9fd7ebb3ad8947d37c699302732584a90cc6a03956005cada12"),
            Item("product/etc/sysconfig/google.xml", 33_857_580, "35190e56363438ad257c4b95d8943467b60afbac149e44ecba87e1a18bcc7e25"),
            Item("product/etc/sysconfig/google_build.xml", 33_857_583, "724875dc95f7fb7eb950714f9a474a9a304e081626d9364647e02409e4bdae9c"),
            Item("product/etc/sysconfig/google-hiddenapi-package-whitelist.xml", 33_857_564, "4a844c03fa85f54e4c0924f9b37767acbafd4aba009a2cf0b5521896a4a2578c"),
            Item("product/etc/sysconfig/google-staged-installer-whitelist.xml", 33_857_566, "c5c27d407dc5f3219de77f94fc2b439195ab8f2d017feb68d4ec595aeb09203c"),
        )),
        Partition("system_ext", 895_483_904, 145_489_920, listOf(
            Item("system_ext/priv-app/GoogleServicesFramework/GoogleServicesFramework.apk", 343_658, "361bf7032e730282aec7b406697d6a01f51da11144f4455998ad070c687e1e9d"),
        )),
    )

    /** microG, which has the same names, and what the system says about it. */
    private val HIDDEN = listOf(
        "product/priv-app/GmsCore", "product/priv-app/FakeStore", "product/app/GsfProxy",
        "product/etc/permissions/privapp-permissions-com.google.android.gms.xml", "product/etc/permissions/privapp-permissions-com.android.vending.xml",
        "product/etc/default-permissions/default-permissions-com.google.android.gms.xml",
        "product/etc/default-permissions/default-permissions-com.android.vending.xml",
        "product/etc/sysconfig/sysconfig-com.google.android.gms.xml", "product/etc/microg.xml",
    ).map { "system/$it" }

    /** There while it lies over the running system. */
    private val MARK = File("/system/product/etc/pc-addons/$NAME")

    fun look(): State {
        val isThere = MARK.isDirectory
        val isListed = runCatching { NAME in Installer.addons() }.onFailure { Log.i(TAG, "add-ons: $it") }.getOrDefault(isThere)
        return if (isListed != isThere) State.Restart(isOn = isListed) else if (isThere) State.On else State.Off
    }

    /** Everything up to the restart. [onStep] gets the name of what it does, and how much of all is done. Blocks. */
    fun add(context: Context, stopper: Containers.Stopper, onStep: (String, Float) -> Unit) {
        // Nothing can lie over a system that runs from the USB drive.
        runCatching { Installer.addons() }.onFailure { throw if ((it as? Refused)?.code == "not_installed") SetupFailure("live") else it }
        val work = File(context.cacheDir, "google").apply { deleteRecursively(); mkdirs() }
        val shares = Shares(SHARES)
        fun <T> doing(step: String, share: String, work: ((Float) -> Unit) -> T): T {
            onStep(step, shares.begin(share))
            return work { onStep(step, if (share == "pieces") shares.loaded(it) else shares.worked(it)) }
        }
        try {
            doing("google_download", "pieces") { download(work, stopper, it) }
            doing("google_make", "files") { onPart ->
                PARTITIONS.forEachIndexed { i, part -> takeOut(work, part) { onPart((i + it) / PARTITIONS.size) } }
            }
            val image = doing("google_make", "image") { makeImage(context, work, it) }
            val zip = File(work, "$NAME.zip")
            doing("google_make", "zip") { pack(image, zip, it) }
            image.delete()
            doing("google_add", "system") { onPart ->
                ParcelFileDescriptor.open(zip, ParcelFileDescriptor.MODE_READ_ONLY).use { Installer.add(it.fileDescriptor, Locale.getDefault().toLanguageTag(), onPart) }
            }
        } finally {
            work.deleteRecursively()
        }
    }

    fun remove() = Installer.remove(NAME)

    fun restart(context: Context) = context.getSystemService(PowerManager::class.java).reboot(null)

    /** The pieces, unpacked, into images that are otherwise empty and take no room for that. */
    private fun download(work: File, stopper: Containers.Stopper, onPart: (Float) -> Unit) {
        val images = PARTITIONS.associateWith { part -> RandomAccessFile(File(work, "${part.name}.img"), "rw").apply { setLength(part.size) } }
        try {
            val total = PIECES.sumOf { it.size }.toFloat()
            var before = 0L
            for (piece in PIECES) {
                val (part, image) = images.entries.first { (part, _) -> piece.first >= part.start && piece.end <= part.start + part.size }
                image.seek(piece.first - part.start)
                Network.part(IMAGE, piece.from, piece.to, stopper, { onPart((before + it) / total) }) { packed -> piece.unpack(packed, image::write) }
                before += piece.size
            }
        } finally {
            images.values.forEach(RandomAccessFile::close)
        }
    }

    private fun takeOut(work: File, part: Partition, onPart: (Float) -> Unit) {
        val image = File(work, "${part.name}.img")
        RandomAccessFile(image, "rw").use { Erofs.setRoot(it, part.files.associate { item -> item.name to item.number }) }
        val folder = File(work, part.name)
        run(work, "/system/bin/fsck.erofs", "--extract=${folder.path}", image.path).close()
        image.delete()
        part.files.forEachIndexed { i, item ->
            onPart((1f + i) / (1 + part.files.size))
            if (sumOf(File(folder, item.name)) != item.sum) throw SetupFailure("damaged")
        }
    }

    /** Runs one of the system's programs; the result is its input, and closing that waits for a good end. */
    private fun run(work: File, vararg words: String): OutputStream {
        val log = File(work, "log")
        val process = ProcessBuilder(*words).redirectErrorStream(true).redirectOutput(log).start()
        return object : java.io.FilterOutputStream(process.outputStream) {
            override fun write(bytes: ByteArray, at: Int, length: Int) = out.write(bytes, at, length)

            override fun close() {
                super.close()
                if (process.waitFor() != 0) throw IOException("${words[0]}: ${log.readText().takeLast(300)}")
            }
        }
    }

    private fun sumOf(file: File): String = file.inputStream().use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        while (true) digest.update(buffer, 0, input.read(buffer).takeIf { it > 0 } ?: break)
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** An EROFS image: compressed, and read-only by its nature. */
    private fun makeImage(context: Context, work: File, onPart: (Float) -> Unit): File {
        val image = File(work, "addon.img")
        // It puts all files behind each other first, and what it makes of them behind those: its room on the disk says how far it is.
        val way = PARTITIONS.sumOf { part -> part.files.sumOf { File(File(work, part.name), it.name).length() } } + IMAGE_SIZE
        val watcher = thread {
            runCatching {
                while (true) {
                    Thread.sleep(WATCH_MS)
                    if (image.exists()) onPart(Os.stat(image.path).st_blocks * BLOCK / way)
                }
            }
        }
        try {
            fillImage(context, work, image)
        } finally {
            watcher.interrupt()
            watcher.join()
        }
        return image
    }

    private fun fillImage(context: Context, work: File, image: File) {
        run(work, "/system/bin/mkfs.erofs", "-zlz4hc,9", "-C65536", "--tar=f", image.path).use { pipe ->
            val tar = Tar(pipe.buffered(256 * 1024))
            for (part in PARTITIONS) {
                for (item in part.files) {
                    val file = File(File(work, part.name), item.name)
                    file.inputStream().use { tar.file(item.place, file.length(), it) }
                    if (item.isPrivileged) tar.file("system/${part.name}/etc/permissions/privapp-permissions-barq-${item.name.removeSuffix(".apk")}.xml", allowlist(context, file))
                    file.delete()
                }
            }
            tar.file("system/product/etc/pc-addons/$NAME/addon.json", manifest().toByteArray())
            HIDDEN.forEach(tar::hide)
            tar.finish()
        }
    }

    /** The system does not start with an app in priv-app that asks for a permission which no list allows it: here is one with all. */
    @Suppress("DEPRECATION")
    private fun allowlist(context: Context, app: File): ByteArray {
        val its = context.packageManager.getPackageArchiveInfo(app.path, PackageManager.GET_PERMISSIONS) ?: throw SetupFailure("damaged")
        val lines = its.requestedPermissions.orEmpty().distinct().sorted().joinToString("") { "        <permission name=\"$it\"/>\n" }
        return """<?xml version="1.0" encoding="utf-8"?>
<permissions>
    <privapp-permissions package="${its.packageName}">
$lines    </privapp-permissions>
</permissions>
""".toByteArray()
    }

    private fun manifest() = JSONObject(mapOf("format" to 1, "name" to NAME, "title" to "Google Play", "android" to 17, "arch" to "x86_64", "version" to VERSION)).toString()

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

    /**
     * The number that Google's services gave this computer. Google asks for it before it lets a device that it does not know use the
     * Play Store. Null until the services have run with the internet.
     */
    fun number(context: Context): String? = runCatching {
        context.contentResolver.query(Uri.parse("content://com.google.android.gsf.gservices"), null, null, arrayOf("android_id"), null)?.use { cursor ->
            if (cursor.moveToFirst() && cursor.columnCount > 1) cursor.getString(1)?.takeIf { it.isNotBlank() } else null
        }
    }.getOrNull()
}
