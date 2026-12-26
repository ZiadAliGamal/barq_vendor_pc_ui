package org.barqos.apps.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.barqos.apps.R

/** One answer of a [ChoiceRow]. */
data class Choice(val value: String, val text: String)

/** Rows that belong together, as Settings has them: a title and a card. */
@Composable
fun Group(title: String, note: String? = null, rows: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.padding(horizontal = 16.dp).semantics { heading() }, MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        Surface(Modifier.fillMaxWidth(), RoundedCornerShape(24.dp), MaterialTheme.colorScheme.surfaceContainerLow) { Column(Modifier.padding(vertical = 8.dp)) { rows() } }
        if (note != null) Text(note, Modifier.padding(horizontal = 16.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun RowScaffold(title: String, about: String?, modifier: Modifier, isEnabled: Boolean, end: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(named(title), color = if (isEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, style = MaterialTheme.typography.titleSmall)
            if (!about.isNullOrEmpty()) Text(about, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        end()
    }
}

@Composable
fun SwitchRow(title: String, about: String?, isOn: Boolean, isEnabled: Boolean = true, onChange: (Boolean) -> Unit) =
    RowScaffold(title, about, Modifier.toggleable(isOn, isEnabled, Role.Switch, onValueChange = onChange), isEnabled) { Switch(isOn, null, enabled = isEnabled) }

@Composable
fun ActionRow(title: String, about: String?, isEnabled: Boolean = true, onClick: () -> Unit) =
    RowScaffold(title, about, Modifier.clickable(isEnabled, role = Role.Button, onClick = onClick), isEnabled) {}

@Composable
fun ButtonRow(title: String, about: String?, button: String, isEnabled: Boolean = true, onClick: () -> Unit) =
    RowScaffold(title, about, Modifier, true) { TextButton(onClick, enabled = isEnabled) { Text(button) } }

@Composable
fun TextRow(title: String, about: String?) = RowScaffold(title, about, Modifier, true) {}

/** Shows what is chosen, and asks with all answers. [hint] says what it is for. */
@Composable
fun ChoiceRow(title: String, choices: List<Choice>, chosen: String, hint: String? = null, isEnabled: Boolean = true, onChoose: (String) -> Unit) {
    var isAsking by remember { mutableStateOf(false) }
    val now = choices.firstOrNull { it.value == chosen }?.text ?: chosen
    RowScaffold(title, listOfNotNull(now, hint).joinToString("\n"), Modifier.clickable(isEnabled, role = Role.DropdownList) { isAsking = true }, isEnabled) {}
    if (!isAsking) return
    AlertDialog(
        onDismissRequest = { isAsking = false },
        title = { Text(named(title)) },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                for (choice in choices) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(choice.value == chosen, role = Role.RadioButton) {
                            isAsking = false
                            if (choice.value != chosen) onChoose(choice.value)
                        },
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        RadioButton(choice.value == chosen, null)
                        Text(choice.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton({ isAsking = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Asks before something that cannot be taken back. */
@Composable
fun Question(title: String, text: String, button: String, onNo: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onNo,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton(onYes) { Text(button, color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onNo) { Text(stringResource(R.string.cancel)) } },
)
