package org.barqos.apps.ui

import android.content.Context
import android.text.BidiFormatter
import java.math.RoundingMode
import java.text.NumberFormat
import org.barqos.apps.R

private val STEPS = mapOf(
    "prepare" to R.string.step_prepare, "download" to R.string.step_download, "unpack" to R.string.step_unpack, "sound" to R.string.step_sound,
    "packages" to R.string.step_packages, "fonts" to R.string.step_fonts, "dotnet" to R.string.step_dotnet, "windows_folder" to R.string.step_windows_folder,
    "mac_layer" to R.string.step_mac_layer, "mac_parts" to R.string.step_mac_parts, "mac_folder" to R.string.step_mac_folder, "libraries" to R.string.step_libraries, "graphics" to R.string.step_graphics, "google_download" to R.string.step_google_download,
    "google_make" to R.string.step_google_make, "google_add" to R.string.step_google_add,
    "arm_download" to R.string.step_arm_download, "arm_make" to R.string.step_arm_make, "arm_add" to R.string.step_arm_add,
)

private val FAILURES = mapOf(
    "offline" to R.string.failure_offline, "space" to R.string.failure_space, "damaged" to R.string.failure_damaged, "packages" to R.string.failure_packages,
    "unreadable" to R.string.failure_unreadable, "architecture" to R.string.failure_architecture,
    "live" to R.string.failure_live,
)

fun Context.stepText(step: String): String = getString(STEPS[step] ?: R.string.step_prepare)

/** A name as it is written, also in a line of the other direction, where "Notepad++" would become "++Notepad". */
fun named(name: String): String = BidiFormatter.getInstance().unicodeWrap(name)

/** "43%" with the digits and the sign of the language, and never 100 before it is true. */
fun percentText(part: Float): String = NumberFormat.getPercentInstance().apply { roundingMode = RoundingMode.DOWN }.format(part)

fun Context.failureText(reason: String): String = getString(FAILURES[reason] ?: R.string.failure_other)
