package org.barqos.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.util.Log

/**
 * Installers and programs open here without a question. The Linux part of the system takes files of every type once it is turned on, and
 * then Android would ask each time. What the person chose for good stays.
 */
object Defaults {
    private val TYPES = listOf(
        "application/x-msdos-program", "application/x-ms-dos-executable", "application/x-msdownload", "application/x-dosexec",
        "application/vnd.microsoft.portable-executable", "application/x-msi", "application/x-apple-diskimage", "application/vnd.apple.installer+xml",
        "application/vnd.debian.binary-package", "application/x-debian-package", "application/x-deb",
    )

    private val ResolveInfo.component get() = ComponentName(activityInfo.packageName, activityInfo.name)

    /** Blocks. */
    @Suppress("DEPRECATION") // The new way has no word for a single type.
    fun keep(context: Context) {
        val packages = context.packageManager
        val own = ComponentName(context, OpenActivity::class.java)
        for (type in TYPES) runCatching {
            val open = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://any/file"), type)
            val apps = packages.queryIntentActivities(open, PackageManager.MATCH_DEFAULT_ONLY)
            val now = packages.resolveActivity(open, PackageManager.MATCH_DEFAULT_ONLY)?.component
            val ours = apps.firstOrNull { it.component == own } ?: return@runCatching
            if (apps.any { it.component == now }) return@runCatching
            val filter = IntentFilter(Intent.ACTION_VIEW, type).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("content")
            }
            packages.addPreferredActivity(filter, ours.match, apps.map { it.component }.toTypedArray(), own)
        }.onFailure { Log.w("BarqApps", "$type: $it") }
    }
}
