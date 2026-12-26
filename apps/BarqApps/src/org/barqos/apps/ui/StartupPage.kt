package org.barqos.apps.ui

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import org.barqos.apps.R
import org.barqos.apps.StartApp
import org.barqos.apps.core.StartupList

/** What opens when the computer starts, and what works in the background from then on. */
@Composable
fun StartupPage(model: StartupModel, hasBack: Boolean, onBack: () -> Unit) {
    val list by model.list.collectAsState()
    val apps by model.apps.collectAsState()
    val selfStarters by model.selfStarters.collectAsState()
    var isAdding by remember { mutableStateOf(false) }
    Scaffold { inner ->
        Box(Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()), Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 760.dp).padding(horizontal = 20.dp, vertical = 20.dp), Arrangement.spacedBy(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasBack) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.startup_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                        Text(stringResource(R.string.startup_intro), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Group(stringResource(R.string.startup_chosen), stringResource(R.string.startup_chosen_note)) {
                    if (list.isEmpty()) TextRow(stringResource(R.string.startup_none), null)
                    for (entry in list) EntryRow(entry, apps?.firstOrNull { it.id == entry.id }, model)
                    FilledTonalButton({ isAdding = true }, Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Text(stringResource(R.string.startup_add)) }
                }
                Group(stringResource(R.string.startup_self), stringResource(R.string.startup_self_note)) {
                    val all = selfStarters
                    if (all == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp))
                    if (all != null && all.isEmpty()) TextRow(stringResource(R.string.startup_self_none), null)
                    for (its in all.orEmpty()) AppRow(its.icon, its.label, null) { Switch(its.isOn, { model.setSelfStarter(its.packageName, it) }, Modifier.semantics { contentDescription = its.label }) }
                }
            }
        }
    }
    if (isAdding) AddDialog(apps, list, { isAdding = false }) {
        isAdding = false
        model.add(it)
    }
}

@Composable
private fun AppIcon(icon: Drawable?) {
    val picture = remember(icon) { icon?.let { runCatching { it.toBitmap(ICON, ICON).asImageBitmap() }.getOrNull() } }
    if (picture == null) Box(Modifier.size(36.dp)) else Image(picture, null, Modifier.size(36.dp))
}

@Composable
private fun AppRow(icon: Drawable?, title: String, about: String?, modifier: Modifier = Modifier, end: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        AppIcon(icon)
        Column(Modifier.weight(1f)) {
            Text(named(title), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            if (about != null) Text(about, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        end()
    }
}

/** An app of the list: how it opens, whether it does, and the way out of the list. */
@Composable
private fun EntryRow(entry: StartupList.Entry, app: StartApp?, model: StartupModel) {
    var isChoosing by remember { mutableStateOf(false) }
    AppRow(app?.icon, app?.label ?: entry.label, null) {
        Box {
            TextButton({ isChoosing = true }, enabled = entry.isOn) { Text(stringResource(if (entry.isHidden) R.string.startup_hidden else R.string.startup_window)) }
            DropdownMenu(isChoosing, { isChoosing = false }) {
                for ((text, isHidden) in listOf(R.string.startup_window to false, R.string.startup_hidden to true)) {
                    DropdownMenuItem({ Text(stringResource(text)) }, {
                        isChoosing = false
                        model.set(entry.copy(isHidden = isHidden))
                    })
                }
            }
        }
        Switch(entry.isOn, { model.set(entry.copy(isOn = it)) }, Modifier.semantics { contentDescription = entry.label })
        IconButton({ model.remove(entry.id) }) { Icon(Icons.Rounded.Close, stringResource(R.string.remove)) }
    }
}

@Composable
private fun AddDialog(apps: List<StartApp>?, list: List<StartupList.Entry>, onClose: () -> Unit, onAdd: (StartApp) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.startup_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(stringResource(R.string.startup_search)) })
                if (apps == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                val taken = list.map { it.id }.toSet()
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(apps.orEmpty().filter { it.id !in taken && it.label.contains(text.trim(), ignoreCase = true) }, { it.id }) { app ->
                        AppRow(app.icon, app.label, null, Modifier.clickable(role = Role.Button) { onAdd(app) }) {}
                    }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val ICON = 108
