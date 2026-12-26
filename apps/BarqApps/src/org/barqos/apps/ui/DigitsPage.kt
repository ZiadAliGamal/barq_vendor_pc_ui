package org.barqos.apps.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import java.util.Locale
import org.barqos.apps.Digits
import org.barqos.apps.R
import org.barqos.apps.core.OwnDigits

/** Both kinds of digits, each as it looks, with the one that the system has now. */
@Composable
private fun Kinds(locale: Locale, own: String, chosen: String, onChoose: (String) -> Unit) {
    Column(Modifier.selectableGroup()) {
        for (digits in listOf(OwnDigits.WESTERN, own)) {
            val (all, day) = Digits.example(locale, digits)
            // Told to be English, a text keeps the digits that it has.
            val asItIs = LocaleList("en")
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).selectable(digits == chosen, role = Role.RadioButton) { onChoose(digits) }.padding(horizontal = 20.dp, vertical = 8.dp),
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                RadioButton(digits == chosen, null)
                Column {
                    Text(all, style = MaterialTheme.typography.titleLarge.copy(localeList = asItIs))
                    Text(day, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium.copy(localeList = asItIs))
                }
            }
        }
    }
}

@Composable
fun DigitsPage(locale: Locale, own: String, chosen: String, hasBack: Boolean, onChoose: (String) -> Unit, onBack: () -> Unit) = Scaffold { inner ->
    Box(Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).padding(horizontal = 20.dp, vertical = 20.dp), Arrangement.spacedBy(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (hasBack) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                Text(stringResource(R.string.digits_title), Modifier.padding(horizontal = 16.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            }
            Group(stringResource(R.string.digits_text), stringResource(R.string.digits_note)) { Kinds(locale, own, chosen) { if (it != chosen) onChoose(it) } }
        }
    }
}

/** [onAnswer] gets null when the person closes it without one. */
@Composable
fun DigitsQuestion(locale: Locale, own: String, now: String, onAnswer: (String?) -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(now) }
    AlertDialog(
        onDismissRequest = { onAnswer(null) },
        title = { Text(stringResource(R.string.digits_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.digits_text))
                Kinds(locale, own, chosen) { chosen = it }
                Text(stringResource(R.string.digits_note), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { Button({ onAnswer(chosen) }) { Text(stringResource(android.R.string.ok)) } },
    )
}
