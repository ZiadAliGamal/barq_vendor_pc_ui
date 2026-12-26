package org.barqos.apps

import android.app.LocaleManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.icu.text.DateFormat
import android.icu.text.NumberingSystem
import android.icu.util.ULocale
import android.os.LocaleList
import android.os.UserManager
import android.util.Log
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import org.barqos.apps.core.OwnDigits

/**
 * The shape of numbers: 123, or the digits that the language of the system has of its own. It is a part of that language
 * (ar-EG-u-nu-latn), where Android looks for it, and ../../../../digits gives it to every text on the screen.
 */
object Digits {
    private const val TAG = "BarqApps"
    private const val NUMBERS = "nu"

    /** What the person reads: the first language of the system. */
    fun language(context: Context): Locale = context.getSystemService(LocaleManager::class.java).systemLocales[0] ?: Locale.getDefault()

    /** The digits that [locale] has beside 123. Null when there is nothing to choose. */
    fun own(locale: Locale): String? = OwnDigits.of(locale.language)

    fun chosen(locale: Locale): String =
        if (NumberingSystem.getInstance(ULocale.forLocale(locale)).name == own(locale)) own(locale)!! else OwnDigits.WESTERN

    fun with(locale: Locale, digits: String): Locale = Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword(NUMBERS, digits).build()

    /** Changes the system, and every window with it. */
    fun choose(context: Context, digits: String) {
        val now = context.getSystemService(LocaleManager::class.java).systemLocales
        val next = LocaleList(*Array(now.size()) { if (it == 0) with(now[0], digits) else now[it] })
        // What Settings calls as well; it is not a part of the SDK.
        runCatching { Class.forName("com.android.internal.app.LocalePicker").getMethod("updateLocales", LocaleList::class.java).invoke(null, next) }
            .onFailure { Log.w(TAG, "digits: $it") }
    }

    /** All ten, and what the day and the time look like with them. */
    fun example(locale: Locale, digits: String): Pair<String, String> {
        val with = ULocale.forLocale(with(locale, digits))
        return NumberingSystem.getInstance(with).description to DateFormat.getInstanceForSkeleton("EEEEdMMMMyjmm", with).format(Date())
    }

    /** Whether the person was asked about [locale] last. From now on, they were. */
    fun isAsked(context: Context, locale: Locale): Boolean {
        val asked = context.getSharedPreferences("digits", Context.MODE_PRIVATE)
        val name = locale.stripExtensions().toLanguageTag()
        return (asked.getString("asked", null) == name).also { asked.edit().putString("asked", name).apply() }
    }

    /** The system speaks another language now: its numbers are a question if it has digits of its own, once for each. */
    fun onLanguage(context: Context, isNew: Boolean) {
        val locale = language(context)
        val page = ComponentName(context, DigitsActivity::class.java)
        val state = if (own(locale) == null) PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        // Settings shows the page only where there is something to choose.
        if (context.packageManager.getComponentEnabledSetting(page) != state) {
            context.packageManager.setComponentEnabledSetting(page, state, PackageManager.DONT_KILL_APP)
        }
        if (!isNew || own(locale) == null || locale.getUnicodeLocaleType(NUMBERS) != null) return
        if (!context.getSystemService(UserManager::class.java).isUserForeground) return
        if (!isAsked(context, locale)) context.startActivity(Intent(context, DigitsDialog::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** The system speaks another language. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_LOCALE_CHANGED) return
        Digits.onLanguage(context, isNew = true)
        inBackground { SystemLook.tell(context, SystemLook.of(context)) }
    }
}

/** Dark or light, another color or another scale. */
class LookReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = inBackground { SystemLook.tell(context, SystemLook.of(context, intent)) }
}

private fun BroadcastReceiver.inBackground(work: () -> Unit) {
    val result = goAsync()
    thread {
        runCatching(work).onFailure { Log.w("BarqApps", "look: $it") }
        result.finish()
    }
}
