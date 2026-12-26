package org.barqos.apps

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import org.barqos.apps.ui.AppsTheme
import org.barqos.apps.ui.FontsModel
import org.barqos.apps.ui.FontsPage

/** Fonts for the programs of the other systems. */
class FontsActivity : ComponentActivity() {
    private val model: FontsModel by viewModels()
    private val chooseFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) model.add(uris) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model.onChooseFiles = { chooseFiles.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream")) }
        setContent { AppsTheme { FontsPage(model, hasBack = !isTaskRoot, onBack = ::finish) } }
    }

    override fun onStart() {
        super.onStart()
        model.look()
    }

    override fun onDestroy() {
        model.onChooseFiles = {}
        super.onDestroy()
    }
}
