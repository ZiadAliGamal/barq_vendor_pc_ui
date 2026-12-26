package org.barqos.apps

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.window.embedding.ActivityEmbeddingController
import org.barqos.apps.ui.AppsTheme
import org.barqos.apps.ui.SpeedModel
import org.barqos.apps.ui.SpeedPage

/** How fast programs of each system run on this computer, and what works in them. */
class SpeedActivity : ComponentActivity() {
    private val model: SpeedModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val hasBack = !isTaskRoot && !ActivityEmbeddingController.getInstance(this).isActivityEmbedded(this)
        setContent { AppsTheme { SpeedPage(model, hasBack, onBack = ::finish) } }
    }

    override fun onStart() {
        super.onStart()
        model.look()
    }
}
