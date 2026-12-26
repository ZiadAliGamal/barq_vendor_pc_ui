package org.barqos.apps.ui

import android.app.Application
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.barqos.apps.Container
import org.barqos.apps.Containers
import org.barqos.apps.Files
import org.barqos.apps.Part
import org.barqos.apps.R
import org.barqos.apps.Setup
import org.barqos.apps.SetupService
import org.barqos.apps.State
import org.barqos.apps.Windows
import org.barqos.apps.WindowsState

class WindowsModel(private val app: Application) : AndroidViewModel(app) {
    val states: StateFlow<Map<Part, State>> = Setup.states

    /** Null while it is being read. */
    val windows = MutableStateFlow<WindowsState?>(null)
    val isBusy = MutableStateFlow(false)
    val messages = SnackbarHostState()

    /** Set by the activity: what only it can open. */
    var onChooseFile: () -> Unit = {}
    var onChooseFolder: () -> Unit = {}

    /** The letter that a folder is being chosen for. */
    private var letter: String? = null

    init {
        viewModelScope.launch {
            // Again after every setup: it may have changed anything.
            states.map { it[Part.WINDOWS]?.isUsable == true }.distinctUntilChanged().collect { if (it) read() }
        }
    }

    /** What changed while the page was away. */
    fun look() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { Setup.look(app) }
            if (windows.value != null) read()
        }
    }

    private fun withContainer(work: suspend (Container) -> Unit) = viewModelScope.launch {
        isBusy.value = true
        val failure = runCatching {
            val container = withContext(Dispatchers.IO) { Setup.container()?.also { Containers.start(app, it.name) } } ?: return@runCatching
            work(container)
        }.exceptionOrNull()
        isBusy.value = false
        if (failure is CancellationException) throw failure
        if (failure != null) messages.showSnackbar(app.failureText("service"))
    }

    private fun read() = withContainer { container ->
        withContext(Dispatchers.IO) { runCatching { Windows.tellSystem(app, container) } }
        windows.value = Windows.state(container)
    }

    fun set(key: String, value: String) {
        // At once on the page; what the container says later is the truth.
        windows.update { it?.copy(settings = it.settings + (key to value)) }
        withContainer { container ->
            Windows.set(container, key, value)
            windows.value = Windows.state(container)
        }
    }

    fun setVersion(file: String, version: String) = withContainer { container ->
        Windows.setVersion(container, file, version)
        windows.value = Windows.state(container)
    }

    fun open(vararg words: String) = withContainer { Windows.open(it, *words) }

    fun chooseFile() = onChooseFile()

    fun addDrive() {
        val taken = windows.value?.drives.orEmpty().map { it.letter }
        letter = ('D'..'Y').map(Char::toString).firstOrNull { it !in taken } ?: return
        onChooseFolder()
    }

    fun onFolder(tree: Uri) = withContainer { container ->
        val chosen = letter ?: return@withContainer
        val folder = withContext(Dispatchers.IO) { Files(app).folderInContainer(tree, container) }
        if (folder == null) {
            viewModelScope.launch { messages.showSnackbar(app.getString(R.string.drive_not_here)) }
            return@withContainer
        }
        Windows.setDrive(container, chosen, folder)
        windows.value = Windows.state(container)
    }

    fun removeDrive(letter: String) = withContainer { container ->
        Windows.setDrive(container, letter, null)
        windows.value = Windows.state(container)
    }

    fun stopAll() = withContainer { container ->
        Windows.stop(container)
        viewModelScope.launch { messages.showSnackbar(app.getString(R.string.stopped_message)) }
    }

    /** Turns it on; when it is on already, installs what is missing and brings the rest up to date. */
    fun turnOn() = SetupService.start(app, Part.WINDOWS)

    fun stopSetup() = Setup.stop()

    fun erase() = withContainer { container ->
        Windows.erase(container)
        windows.value = null
        SetupService.start(app, Part.WINDOWS)
    }
}
