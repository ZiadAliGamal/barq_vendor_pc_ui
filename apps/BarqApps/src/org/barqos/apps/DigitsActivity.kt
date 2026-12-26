package org.barqos.apps

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.window.embedding.ActivityEmbeddingController
import java.util.Locale
import org.barqos.apps.ui.AppsTheme
import org.barqos.apps.ui.DigitsPage
import org.barqos.apps.ui.DigitsQuestion

/** The shape of numbers. Settings shows it among its own pages, for a language that has digits of its own. */
class DigitsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val locale = Digits.language(this)
        val own = Digits.own(locale) ?: return finish()
        val hasBack = !isTaskRoot && !ActivityEmbeddingController.getInstance(this).isActivityEmbedded(this)
        setContent { AppsTheme { DigitsPage(locale, own, Digits.chosen(locale), hasBack, onChoose = { Digits.choose(this, it) }, onBack = ::finish) } }
    }
}

/** The same as a question, after a language was chosen: in the first setup or in Settings. */
class DigitsDialog : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The system may still be on its way to the language that was chosen this moment.
        val locale = intent.getStringExtra("language")?.let(Locale::forLanguageTag)?.takeIf { it.language.isNotEmpty() } ?: Digits.language(this)
        val own = Digits.own(locale) ?: return finish()
        Digits.isAsked(this, locale)
        setContent {
            AppsTheme {
                DigitsQuestion(locale, own, Digits.chosen(locale)) { digits ->
                    // It has been answered, also when that changes nothing.
                    if (digits != null && Digits.language(this).language == locale.language) Digits.choose(this, digits)
                    finish()
                }
            }
        }
    }
}
