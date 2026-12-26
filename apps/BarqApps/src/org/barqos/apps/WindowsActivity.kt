package org.barqos.apps

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.window.embedding.ActivityEmbeddingController
import org.barqos.apps.ui.AppsTheme
import org.barqos.apps.ui.WindowsModel
import org.barqos.apps.ui.WindowsPage

/** Everything one can set for Windows programs. Settings shows it among its own pages. */
class WindowsActivity : ComponentActivity() {
    private val model: WindowsModel by viewModels()
    private val chooseFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) startActivity(Intent(this, OpenActivity::class.java).setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
    private val chooseFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) model.onFolder(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model.onChooseFile = { chooseFile.launch(arrayOf("*/*")) }
        model.onChooseFolder = { chooseFolder.launch(null) }
        // Beside the list of Settings nothing lies behind this page.
        val hasBack = !isTaskRoot && !ActivityEmbeddingController.getInstance(this).isActivityEmbedded(this)
        setContent { AppsTheme { WindowsPage(model, hasBack, onBack = ::finish) } }
    }

    override fun onStart() {
        super.onStart()
        model.look()
    }

    override fun onDestroy() {
        model.onChooseFile = {}
        model.onChooseFolder = {}
        super.onDestroy()
    }
}
