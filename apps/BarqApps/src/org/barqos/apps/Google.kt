package org.barqos.apps

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import java.io.File
import java.io.RandomAccessFile
import org.barqos.apps.core.Erofs
import org.barqos.apps.core.Piece
import org.barqos.apps.core.Share
import org.barqos.apps.core.Tar

/**
 * Google's services and the Play Store. Google does not let a system carry them, so the person adds them: this computer fetches
 * them from Google itself, out of its system image of Android 17 for PCs (the one for the Android Emulator, 2.2 GB, of which it takes
 * the 200 MB that they are in). They become an image that lies over the system (an add-on of the installer) and hides microG, whose
 * names they have. Updates of the system keep it, the Play Store keeps the apps up to date, and taking it out brings microG back.
 *
 * The parts of the set belong together: services of another Android version end at the start.
 */
object Google : AddOn("google-apps", "Google Play", "17-26.11.36", "google", 207_500_000L) {
    private const val IMAGE = "https://dl.google.com/android/repository/sys-img/google_apis_playstore/x86_64-37.0_r08.zip"

    override val shares = listOf(Share("pieces", 199, 0), Share("files", 0, 12), Share("image", 0, 45), Share("zip", 0, 6), Share("system", 0, 12))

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

    override fun fetch(job: Job, onPart: (Float) -> Unit) {
        val total = PIECES.sumOf { it.size }.toFloat()
        val images = PARTITIONS.associate { part -> File(job.folder, "${part.name}.img") to (part.start..<part.start + part.size) }
        download(job, IMAGE, PIECES, images) { onPart(it / total) }
    }

    override fun takeOut(job: Job, onPart: (Float) -> Unit) = PARTITIONS.forEachIndexed { i, part ->
        takeOut(job, part) { onPart((i + it) / PARTITIONS.size) }
    }

    private fun takeOut(job: Job, part: Partition, onPart: (Float) -> Unit) {
        val image = File(job.folder, "${part.name}.img")
        RandomAccessFile(image, "rw").use { Erofs.setRoot(it, part.files.associate { item -> item.name to item.number }) }
        val folder = File(job.folder, part.name)
        run(job, "/system/bin/fsck.erofs", "--extract=${folder.path}", image.path).close()
        image.delete()
        part.files.forEachIndexed { i, item ->
            onPart((1f + i) / (1 + part.files.size))
            if (sumOf(File(folder, item.name)) != item.sum) throw SetupFailure("damaged")
        }
    }

    override fun size(job: Job) = PARTITIONS.sumOf { part -> part.files.sumOf { File(File(job.folder, part.name), it.name).length() } }

    override fun fill(job: Job, tar: Tar) {
        for (part in PARTITIONS) {
            for (item in part.files) {
                val file = File(File(job.folder, part.name), item.name)
                file.inputStream().use { tar.file(item.place, file.length(), it) }
                if (item.isPrivileged) tar.file("system/${part.name}/etc/permissions/privapp-permissions-barq-${item.name.removeSuffix(".apk")}.xml", allowlist(job.context, file))
                file.delete()
            }
        }
        HIDDEN.forEach(tar::hide)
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
