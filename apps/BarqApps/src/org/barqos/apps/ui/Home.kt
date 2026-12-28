package org.barqos.apps.ui

import android.text.format.Formatter
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shop
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.barqos.apps.Part
import org.barqos.apps.Program
import org.barqos.apps.R
import org.barqos.apps.State

/** One page: a card for each kind of programs, off, on its way or on with what one does with it. */
@Composable
fun Home(model: HomeModel) {
    val states by model.states.collectAsState()
    Scaffold(snackbarHost = { SnackbarHost(model.messages) }) { inner ->
        Box(Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 760.dp).padding(horizontal = 24.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.app_name), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.intro), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PartCard(Part.GOOGLE, Icons.Rounded.Shop, R.string.google_title, R.string.google_about, R.string.google_size, states, model) { Google(model) }
                PartCard(Part.ARM, Icons.Rounded.SportsEsports, R.string.arm_title, R.string.arm_about, R.string.arm_size, states, model) { Arm(model) }
                PartCard(Part.UBUNTU, Icons.Rounded.Terminal, R.string.ubuntu_title, R.string.ubuntu_about, R.string.ubuntu_size, states, model) { Ubuntu(model) }
                PartCard(Part.WINDOWS, Icons.Rounded.Window, R.string.windows_title, R.string.windows_about, R.string.windows_size, states, model) { Windows(model) }
                PartCard(Part.MAC, Icons.Rounded.Laptop, R.string.mac_title, R.string.mac_about, R.string.mac_size, states, model) { Mac(model) }
                Surface(Modifier.fillMaxWidth(), RoundedCornerShape(28.dp), MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.padding(vertical = 12.dp)) {
                        PageRow(Icons.Rounded.Speed, R.string.compare_title, R.string.compare_summary) { model.openSpeedPage() }
                        if (states.getValue(Part.UBUNTU).isUsable) PageRow(Icons.Rounded.TextFields, R.string.fonts_title, R.string.fonts_summary) { model.openFontsPage() }
                    }
                }
                if (states.getValue(Part.UBUNTU).isUsable) Remove(model)
            }
        }
    }
}

@Composable
private fun PartCard(part: Part, icon: ImageVector, title: Int, about: Int, size: Int, states: Map<Part, State>, model: HomeModel, content: @Composable () -> Unit) {
    val state = states.getValue(part)
    val isOtherBusy = states.any { (other, its) -> other != part && its is State.Working }
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(28.dp), MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(24.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), Alignment.Center) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(about), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.isUsable) Icon(Icons.Rounded.CheckCircle, stringResource(R.string.ready), tint = MaterialTheme.colorScheme.primary)
            }
            when (state) {
                State.Looking -> LinearProgressIndicator(Modifier.fillMaxWidth())
                State.Off -> {
                    TurnOn(stringResource(size), R.string.turn_on, !isOtherBusy) { model.turnOn(part) }
                    if (part == Part.GOOGLE || part == Part.ARM) TextButton({ model.openTerms() }) { Text(stringResource(R.string.google_terms)) }
                }
                is State.Working -> Working(state) { model.stop() }
                is State.Failed -> TurnOn(LocalContext.current.failureText(state.reason), R.string.try_again, !isOtherBusy, isError = true) { model.turnOn(part) }.also { if (state.isUpdate) content() }
                is State.Restart -> TurnOn(stringResource(restartText(part, state.isOn)), R.string.restart, !isOtherBusy) { model.restart() }
                State.Old -> {
                    TurnOn(stringResource(if (part == Part.MAC) R.string.mac_old else R.string.windows_old), R.string.update, !isOtherBusy) { model.turnOn(part) }
                    content()
                }
                State.On -> content()
            }
        }
    }
}

private fun restartText(part: Part, isOn: Boolean) = when (part) {
    Part.ARM -> if (isOn) R.string.arm_restart_on else R.string.arm_restart_off
    else -> if (isOn) R.string.google_restart_on else R.string.google_restart_off
}

/** A page of its own. */
@Composable
private fun PageRow(icon: ImageVector, title: Int, about: Int, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 24.dp, vertical = 12.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(about), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** What there is to know, and the button for it. */
@Composable
internal fun TurnOn(text: String, button: Int, isEnabled: Boolean, isError: Boolean = false, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        val color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        Text(text, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, color, style = MaterialTheme.typography.bodyMedium)
        Button(onClick, enabled = isEnabled) { Text(stringResource(button)) }
    }
}

@Composable
internal fun Working(state: State.Working, onStop: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(LocalContext.current.stepText(state.step), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
            Text(percentText(state.done), Modifier.padding(horizontal = 8.dp), MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            TextButton(onStop) { Text(stringResource(R.string.stop)) }
        }
        Bar(state.done)
        Text(stringResource(R.string.goes_on), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** How far something is: it glides there instead of jumping. */
@Composable
internal fun Bar(done: Float) {
    val shown by animateFloatAsState(done, label = "done")
    LinearProgressIndicator({ shown }, Modifier.fillMaxWidth())
}

// ---- Google Play ----

@Composable
private fun Google(model: HomeModel) {
    var isAsking by remember { mutableStateOf(false) }
    var isRegistering by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.google_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Actions {
            Button({ model.openPlay() }) { Text(stringResource(R.string.open_play)) }
            OutlinedButton({ model.lookAtNumber(); isRegistering = true }) { Text(stringResource(R.string.google_register)) }
            TextButton({ isAsking = true }) { Text(stringResource(R.string.remove)) }
        }
        Text(stringResource(R.string.google_limits), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (isAsking) {
        Question(stringResource(R.string.google_remove_title), stringResource(R.string.google_remove_text), stringResource(R.string.remove), { isAsking = false }) {
            isAsking = false
            model.removeAddOn(Part.GOOGLE)
        }
    }
    if (isRegistering) Register(model) { isRegistering = false }
}

/** The number that Google asks for on its page for devices that it does not know. */
@Composable
private fun Register(model: HomeModel, onClose: () -> Unit) {
    val number by model.number.collectAsState()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.google_register)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(if (number == null) R.string.google_no_number else R.string.google_register_text))
                number?.let { SelectionContainer { Text(it, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace) } }
            }
        },
        confirmButton = {
            if (number != null) TextButton({ model.register(); onClose() }) { Text(stringResource(R.string.google_open_page)) }
            else TextButton({ model.lookAtNumber() }) { Text(stringResource(R.string.try_again)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

// ---- ARM ----

@Composable
private fun Arm(model: HomeModel) {
    var isAsking by remember { mutableStateOf(false) }
    Actions { TextButton({ isAsking = true }) { Text(stringResource(R.string.remove)) } }
    if (isAsking) {
        Question(stringResource(R.string.arm_remove_title), stringResource(R.string.arm_restart_off), stringResource(R.string.remove), { isAsking = false }) {
            isAsking = false
            model.removeAddOn(Part.ARM)
        }
    }
}

// ---- Ubuntu ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Ubuntu(model: HomeModel) {
    val installed by model.installed.collectAsState()
    val found by model.found.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Actions {
            OutlinedButton({ model.openTerminal() }) { Text(stringResource(R.string.open_terminal)) }
        }
        Text(stringResource(R.string.ubuntu_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth(), singleLine = true, shape = CircleShape,
            placeholder = { Text(stringResource(R.string.search)) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { model.search(text) },
        )
        if (text.isBlank()) {
            for (program in Program.POPULAR) ProgramRow(model, program.name, stringResource(program.about), program.packages, program.main in installed)
        } else {
            found?.let { results ->
                if (results.isEmpty()) Text(stringResource(R.string.nothing_found), style = MaterialTheme.typography.bodyMedium)
                for (result in results) ProgramRow(model, result.name, result.about, result.name, result.name in installed)
            }
        }
    }
}

@Composable
private fun ProgramRow(model: HomeModel, name: String, about: String, packages: String, isInstalled: Boolean) {
    val busy by model.busy.collectAsState()
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(named(name), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val work = busy
        when {
            work?.packages == packages -> {
                Text(percentText(work.done), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                CircularProgressIndicator({ work.done }, Modifier.size(28.dp))
            }
            isInstalled -> TextButton({ model.change(name, packages, isInstall = false) }, enabled = work == null) { Text(stringResource(R.string.remove)) }
            else -> OutlinedButton({ model.change(name, packages, isInstall = true) }, enabled = work == null) { Text(stringResource(R.string.install)) }
        }
    }
}

// ---- Windows ----

@Composable
private fun Windows(model: HomeModel) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.windows_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Actions {
            Button({ model.chooseWindowsFile() }) { Text(stringResource(R.string.open_file)) }
            OutlinedButton({ model.openWindowsPage() }) { Text(stringResource(R.string.windows_settings)) }
        }
        Text(stringResource(R.string.windows_limits), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---- Mac ----

@Composable
private fun Mac(model: HomeModel) {
    val programs by model.macPrograms.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.mac_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Actions { Button({ model.chooseMacFile() }) { Text(stringResource(R.string.mac_open_file)) } }
        for ((app, name) in programs) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton({ model.removeMac(app) }) { Text(stringResource(R.string.remove)) }
            }
        }
        Text(stringResource(R.string.mac_limits), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---- all ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Remove(model: HomeModel) {
    var isAsking by remember { mutableStateOf(false) }
    val size by model.size.collectAsState()
    Row(verticalAlignment = Alignment.CenterVertically) {
        val taken = size?.let { stringResource(R.string.takes, Formatter.formatShortFileSize(LocalContext.current, it)) }.orEmpty()
        Text(taken, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton({ isAsking = true }) { Text(stringResource(R.string.remove_all), color = MaterialTheme.colorScheme.error) }
    }
    if (!isAsking) return
    Question(stringResource(R.string.remove_all_title), stringResource(R.string.remove_all_text), stringResource(R.string.remove_all), { isAsking = false }) {
        isAsking = false
        model.removeAll()
    }
}
