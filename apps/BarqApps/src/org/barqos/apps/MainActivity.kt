package org.barqos.apps

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import kotlin.concurrent.thread
import org.barqos.apps.ui.AppsTheme
import org.barqos.apps.ui.Home
import org.barqos.apps.ui.HomeModel

/** Programs of Ubuntu, Windows and Mac: turning them on, and what one does with them then. */
class MainActivity : ComponentActivity() {
    private val model: HomeModel by viewModels()
    private val chooseFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { open(it, Part.WINDOWS) }
    private val chooseMacFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { open(it, Part.MAC) }

    private fun open(uri: Uri?, part: Part) {
        if (uri == null) return
        startActivity(Intent(this, OpenActivity::class.java).setData(uri).putExtra(OpenActivity.EXTRA_PART, part.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model.onChooseFile = { chooseFile.launch(arrayOf("*/*")) }
        model.onChooseMacFile = { chooseMacFile.launch(arrayOf("*/*")) }
        model.onOpenTerminal = { packageManager.getLaunchIntentForPackage("org.lineageos.pcterminal")?.let(::startActivity) }
        setContent { AppsTheme { Home(model) } }
    }

    override fun onStart() {
        super.onStart()
        model.look()
        thread { Defaults.keep(applicationContext) }
    }

    override fun onDestroy() {
        model.onChooseFile = {}
        model.onChooseMacFile = {}
        model.onOpenTerminal = {}
        super.onDestroy()
    }
}
