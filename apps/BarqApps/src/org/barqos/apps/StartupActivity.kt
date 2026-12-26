package org.barqos.apps

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.window.embedding.ActivityEmbeddingController
import org.barqos.apps.ui.AppsTheme
import org.barqos.apps.ui.StartupModel
import org.barqos.apps.ui.StartupPage

/** What opens by itself when the computer starts. Settings shows it among its own pages. */
class StartupActivity : ComponentActivity() {
    private val model: StartupModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val hasBack = !isTaskRoot && !ActivityEmbeddingController.getInstance(this).isActivityEmbedded(this)
        setContent { AppsTheme { StartupPage(model, hasBack, onBack = ::finish) } }
    }

    override fun onStart() {
        super.onStart()
        model.look()
    }
}
