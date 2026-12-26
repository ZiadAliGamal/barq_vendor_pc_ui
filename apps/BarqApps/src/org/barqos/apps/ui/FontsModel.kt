package org.barqos.apps.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.barqos.apps.Container
import org.barqos.apps.Containers
import org.barqos.apps.Files
import org.barqos.apps.Fonts
import org.barqos.apps.FontsState
import org.barqos.apps.R
import org.barqos.apps.Setup
import org.barqos.apps.SetupFailure

class FontsModel(private val app: Application) : AndroidViewModel(app) {
    /** Null while it is being read. */
    val state = MutableStateFlow<FontsState?>(null)

    /** What is being changed now, by the names of assets/fonts.sh, and how much of it is done. */
    val busy = MutableStateFlow<Busy?>(null)
    val messages = SnackbarHostState()

    /** Set by the activity: what only it can open. */
    var onChooseFiles: () -> Unit = {}

    fun look() = withContainer { state.value = Fonts.state(it) }

    private fun withContainer(work: suspend (Container) -> Unit) = viewModelScope.launch {
        val failure = runCatching {
            val container = withContext(Dispatchers.IO) { Setup.container()?.also { Containers.start(app, it.name) } } ?: return@runCatching
            work(container)
        }.exceptionOrNull() ?: return@launch
        if (failure is CancellationException) throw failure
        val reason = (failure as? SetupFailure)?.reason ?: "service"
        messages.showSnackbar(if (reason == "font") app.getString(R.string.fonts_failed) else app.failureText(reason))
    }

    private fun change(action: String, values: suspend (Container) -> Map<String, String> = { emptyMap() }) {
        if (busy.value != null) return
        busy.value = Busy(action, 0f)
        withContainer { container ->
            Fonts.change(app, container, action, values(container)) { busy.value = Busy(action, it) }
            state.value = Fonts.state(container)
            viewModelScope.launch { messages.showSnackbar(app.getString(R.string.fonts_restart)) }
        }.invokeOnCompletion { busy.value = null }
    }

    fun addMicrosoft() = change("microsoft")

    fun addWindows() = change("windows")

    fun chooseFiles() = onChooseFiles()

    fun add(uris: List<Uri>) = change("add") { container ->
        val files = Files(app)
        val paths = withContext(Dispatchers.IO) { uris.mapNotNull { files.inContainer(it, container) } }
        if (paths.isEmpty()) throw SetupFailure("unreadable")
        mapOf("FILES" to paths.joinToString("\n"))
    }

    fun remove(kind: String, file: String? = null) = change("remove") { mapOf("KIND" to kind) + listOfNotNull(file?.let { "FILES" to it }) }

    fun readLicense() {
        val page = Intent(Intent.ACTION_VIEW, Uri.parse("https://corefonts.sourceforge.net/eula.htm")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { app.startActivity(page) }
    }
}
