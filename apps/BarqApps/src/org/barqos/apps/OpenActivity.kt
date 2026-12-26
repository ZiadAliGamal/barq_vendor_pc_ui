package org.barqos.apps

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.barqos.apps.core.Kind
import org.barqos.apps.core.Names
import org.barqos.apps.ui.AppsTheme
import org.barqos.apps.ui.OpenDialog
import org.barqos.apps.ui.failureText

/** What the dialog shows for a file that somebody opened. */
sealed interface Opening {
    data object Looking : Opening

    /** What it needs is not turned on. */
    data class Missing(val part: Part, val file: String) : Opening

    data class Deb(val fields: Map<String, String>, val isWorking: Boolean = false, val done: Float = 0f) : Opening

    data class Installed(val name: String) : Opening

    data class Failed(val reason: String) : Opening
}

/** Opens a Windows program, or shows what a .deb is and installs it. From Files, from Downloads and from the page of this app. */
class OpenActivity : ComponentActivity() {
    private val opening = MutableStateFlow<Opening>(Opening.Looking)
    private var container: Container? = null
    private var path: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data
        if (uri == null || !isAllowed(uri)) return finish()
        setContent { AppsTheme { OpenDialog(opening, onInstall = ::install, onTurnOn = ::turnOn, onClose = ::finish) } }
        lifecycleScope.launch { open(uri) }
    }

    /**
     * This app runs as the system and could read files that the app which sends this may not. So that app has to be allowed to read
     * the file itself; this app's own page is.
     */
    private fun isAllowed(uri: Uri): Boolean = uri.scheme == "content" && (
        initialCaller.uid == applicationInfo.uid ||
            runCatching { initialCaller.checkContentUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        )

    private suspend fun open(uri: Uri) {
        val files = Files(this)
        val name = withContext(Dispatchers.IO) { files.nameOf(uri) }
        val kind = Names.kindOf(name)
        val part = when (intent.getStringExtra(EXTRA_PART)?.let(Part::valueOf) ?: kind) {
            Part.MAC, Kind.MAC -> Part.MAC
            Kind.DEB -> Part.UBUNTU
            else -> Part.WINDOWS
        }
        withContext(Dispatchers.IO) { Setup.look(applicationContext) }
        if (Setup.states.value[part]?.isUsable != true) {
            opening.value = Opening.Missing(part, name)
            return
        }
        val inside = withContext(Dispatchers.IO) {
            container = runCatching { Setup.container() }.getOrNull()
            container?.let { files.inContainer(uri, it) }
        }
        val its = container
        if (its == null || inside == null) {
            opening.value = Opening.Failed(if (its == null) "service" else "unreadable")
            return
        }
        path = inside
        val failure = runCatching { if (part == Part.UBUNTU) showDeb(its, inside) else openProgram(part, its, inside, name) }.exceptionOrNull() ?: return
        opening.value = Opening.Failed((failure as? SetupFailure)?.reason ?: "service")
    }

    private suspend fun openProgram(part: Part, container: Container, path: String, name: String) {
        withContext(Dispatchers.IO) {
            Containers.start(this@OpenActivity, container.name)
            if (part == Part.WINDOWS) runCatching { Windows.tellSystem(this@OpenActivity, container) }
            if (part == Part.MAC) Containers.open(container.name, listOf("barq-mac", "open", path))
        }
        if (part == Part.WINDOWS) Windows.open(container, "open", path)
        // Its window takes some seconds.
        Toast.makeText(this, getString(R.string.opening, name), Toast.LENGTH_LONG).show()
        finish()
    }

    private suspend fun showDeb(container: Container, path: String) {
        withContext(Dispatchers.IO) { Containers.start(this@OpenActivity, container.name) }
        opening.value = Programs.describe(container, path)?.let { Opening.Deb(it) } ?: Opening.Failed("unreadable")
    }

    private fun install() {
        val deb = opening.value as? Opening.Deb ?: return
        val its = container ?: return
        val file = path ?: return
        opening.value = deb.copy(isWorking = true)
        lifecycleScope.launch {
            val failure = runCatching { Programs.installDeb(applicationContext, its, file) { opening.value = deb.copy(isWorking = true, done = it) } }.exceptionOrNull()
            opening.value = if (failure == null) Opening.Installed(deb.fields.getValue("package")) else Opening.Failed((failure as? SetupFailure)?.reason ?: "service")
        }
    }

    private fun turnOn(part: Part) {
        SetupService.start(this, part)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    companion object {
        /** From this app's own pages, for a file whose name does not say it: a .zip with a program for Mac. */
        const val EXTRA_PART = "part"
    }
}
