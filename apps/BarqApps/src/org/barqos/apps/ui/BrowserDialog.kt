package org.barqos.apps.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.StateFlow
import org.barqos.apps.Browser
import org.barqos.apps.R
import org.barqos.apps.State

@Composable
fun BrowserDialog(state: StateFlow<State>, onInstall: () -> Unit, onClose: () -> Unit) {
    val now by state.collectAsState()
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(if (now is State.Working) R.string.installing_title else R.string.install_title, named(Browser.NAME))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (val it = now) {
                    is State.Working -> {
                        Text(percentText(it.done), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                        Bar(it.done)
                        Text(context.stepText(it.step), style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(R.string.goes_on), style = MaterialTheme.typography.bodySmall)
                    }
                    is State.Failed -> Text(context.failureText(it.reason))
                    else -> Text(stringResource(R.string.about_chrome))
                }
            }
        },
        confirmButton = {
            if (now is State.Working) TextButton(onClose) { Text(stringResource(R.string.close)) }
            else Button(onInstall) { Text(stringResource(if (now is State.Failed) R.string.try_again else R.string.install)) }
        },
        dismissButton = { if (now !is State.Working) TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
