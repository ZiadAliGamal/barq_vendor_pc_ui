package org.barqos.apps.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.StateFlow
import org.barqos.apps.Opening
import org.barqos.apps.Part
import org.barqos.apps.R

@Composable
fun OpenDialog(opening: StateFlow<Opening>, onInstall: () -> Unit, onTurnOn: (Part) -> Unit, onClose: () -> Unit) {
    val now by opening.collectAsState()
    val isWorking = (now as? Opening.Package)?.isWorking == true
    AlertDialog(
        onDismissRequest = { if (!isWorking) onClose() },
        title = { Text(titleOf(now)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                textOf(now)?.let { Text(it) }
                val its = now as? Opening.Package
                when {
                    now is Opening.Looking -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    its?.isWorking == true -> {
                        Text(percentText(its.done), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                        Bar(its.done)
                    }
                    its != null -> Text(stringResource(if (its.version == null) R.string.appimage_warning else R.string.deb_warning), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            when (val it = now) {
                is Opening.Missing -> Button({ onTurnOn(it.part) }) { Text(stringResource(R.string.turn_on)) }
                is Opening.Package -> Button(onInstall, enabled = !it.isWorking) { Text(stringResource(R.string.install)) }
                else -> TextButton(onClose) { Text(stringResource(if (it is Opening.Looking) R.string.cancel else R.string.close)) }
            }
        },
        dismissButton = {
            if (now is Opening.Missing || now is Opening.Package && !isWorking) TextButton(onClose) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun titleOf(now: Opening): String = when (now) {
    Opening.Looking -> stringResource(R.string.looking)
    is Opening.Missing -> stringResource(
        when (now.part) {
            Part.WINDOWS -> R.string.windows_missing_title
            Part.MAC -> R.string.mac_missing_title
            else -> R.string.ubuntu_missing_title
        },
    )
    is Opening.Package -> stringResource(if (now.isWorking) R.string.installing_title else R.string.install_title, named(now.name))
    is Opening.Installed -> stringResource(R.string.installed_title, named(now.name))
    is Opening.Failed -> stringResource(R.string.open_failed_title)
}

@Composable
private fun textOf(now: Opening): String? = when (now) {
    Opening.Looking -> null
    is Opening.Missing -> stringResource(
        when (now.part) {
            Part.WINDOWS -> R.string.windows_missing_text
            Part.MAC -> R.string.mac_missing_text
            else -> if (now.isAppImage) R.string.appimage_missing_text else R.string.ubuntu_missing_text
        },
        now.file,
    )
    is Opening.Package -> now.version?.let { now.about.orEmpty() + "\n" + stringResource(R.string.version, it) }
    is Opening.Installed -> stringResource(R.string.installed_text)
    is Opening.Failed -> LocalContext.current.failureText(now.reason)
}
