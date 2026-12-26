package org.barqos.apps

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.barqos.apps.ui.AppsTheme
import org.barqos.apps.ui.Bar
import org.barqos.apps.ui.percentText
import org.barqos.apps.ui.stepText

/**
 * The page for Google's apps in the first setup opens this one with the words it has for the installer's add-ons: it installs them,
 * and says how that ended.
 */
class GoogleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getStringExtra("name") != "google-apps") return finish()
        setContent { AppsTheme { Progress() } }
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { Setup.look(applicationContext) }
            if (savedInstanceState == null && Setup.states.value[Part.GOOGLE].let { it is State.Off || it is State.Failed }) {
                SetupService.start(this@GoogleActivity, Part.GOOGLE)
                Setup.states.first { it[Part.GOOGLE] is State.Working }
            }
            end(Setup.states.first { it[Part.GOOGLE] !is State.Working && it[Part.GOOGLE] !is State.Looking }.getValue(Part.GOOGLE))
        }
    }

    private fun end(state: State) {
        when (state) {
            is State.Failed -> setResult(RESULT_CANCELED, Intent().putExtra("error", ERRORS[state.reason] ?: "io"))
            State.Off -> setResult(RESULT_CANCELED)
            else -> setResult(RESULT_OK)
        }
        finish()
    }

    @Composable
    private fun Progress() {
        val states by Setup.states.collectAsState()
        val working = states[Part.GOOGLE] as? State.Working
        AlertDialog(
            onDismissRequest = {},
            title = { Text(LocalContext.current.stepText(working?.step ?: "google_download")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(percentText(working?.done ?: 0f), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                    Bar(working?.done ?: 0f)
                }
            },
            confirmButton = { TextButton({ Setup.stop() }) { Text(stringResource(R.string.stop)) } },
        )
    }

    private companion object {
        /** Our reasons in the installer's words. */
        val ERRORS = mapOf("offline" to "offline", "space" to "no_room")
    }
}
