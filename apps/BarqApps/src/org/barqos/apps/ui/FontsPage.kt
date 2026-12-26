package org.barqos.apps.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.barqos.apps.FontsState
import org.barqos.apps.R

/** The fonts that programs of Ubuntu, Windows and Mac have, and where more of them come from. */
@Composable
fun FontsPage(model: FontsModel, hasBack: Boolean, onBack: () -> Unit) {
    val state by model.state.collectAsState()
    val busy by model.busy.collectAsState()
    Scaffold(snackbarHost = { SnackbarHost(model.messages) }) { inner ->
        Box(Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()), Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 760.dp).padding(horizontal = 20.dp, vertical = 20.dp), Arrangement.spacedBy(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasBack) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.fonts_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                        Text(stringResource(R.string.fonts_intro), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                val now = state
                if (now == null) LinearProgressIndicator(Modifier.fillMaxWidth()) else Sections(model, now, busy)
            }
        }
    }
}

@Composable
private fun Sections(model: FontsModel, state: FontsState, busy: Busy?) {
    Group(stringResource(R.string.fonts_free)) { TextRow("Segoe UI · Calibri · Cambria · Arial · Times New Roman · Tahoma · Courier New", stringResource(R.string.fonts_free_about)) }
    Group(stringResource(R.string.fonts_microsoft), stringResource(R.string.fonts_license)) {
        Source(stringResource(R.string.fonts_microsoft_about), "microsoft", state.hasMicrosoft, busy, model::addMicrosoft) { model.remove("microsoft") }
        TextButton(model::readLicense, Modifier.padding(horizontal = 8.dp)) { Text(stringResource(R.string.fonts_show_license)) }
    }
    Group(stringResource(R.string.fonts_here)) {
        if (state.isHere || state.hasWindows) Source(stringResource(R.string.fonts_here_about), "windows", state.hasWindows, busy, model::addWindows) { model.remove("windows") }
        else TextRow(stringResource(R.string.fonts_here_none), null)
    }
    Group(stringResource(R.string.fonts_own), stringResource(R.string.fonts_add_about)) {
        for (font in state.own) ButtonRow(font.name.ifEmpty { font.file }, font.file, stringResource(R.string.remove), busy == null) { model.remove("own", font.file) }
        if (busy?.packages == "add") Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Bar(busy.done) }
        FilledTonalButton(model::chooseFiles, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), enabled = busy == null) { Text(stringResource(R.string.fonts_add)) }
    }
}

/** Where a set of fonts comes from, with the way to get it, how far that is, or the way to give it back. */
@Composable
private fun Source(about: String, action: String, isThere: Boolean, busy: Busy?, onAdd: () -> Unit, onRemove: () -> Unit) {
    if (busy?.packages == action) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
            Text(percentText(busy.done), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            Bar(busy.done)
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Text(about, Modifier.weight(1f), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            if (isThere) TextButton(onRemove, enabled = busy == null) { Text(stringResource(R.string.remove)) }
            else FilledTonalButton(onAdd, enabled = busy == null) { Text(stringResource(R.string.install)) }
        }
    }
}
