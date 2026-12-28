package org.barqos.apps.ui

import android.app.Application
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

    /** How much goes on at once. Only on the main thread. */
    private var works = 0
    private var reading: Job? = null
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
        works++
        isBusy.value = true
        val failure = runCatching {
            val container = withContext(Dispatchers.IO) { Setup.container()?.also { Containers.start(app, it.name) } } ?: return@runCatching
            work(container)
        }.exceptionOrNull()
        isBusy.value = --works > 0
        if (failure is CancellationException) throw failure
        if (failure != null) messages.showSnackbar(app.failureText("service"))
    }

    /** What was read last counts: one that is still on its way is out of date. */
    private fun read() {
        reading?.cancel()
        reading = withContainer { container ->
            withContext(Dispatchers.IO) { runCatching { Windows.tellSystem(app, container) } }
            readSettings(container)
            val installed = Windows.installed(container)
            windows.update { it?.copy(installed = installed) }
        }
    }

    /** All that is quick to know. The list of the installed programs stays as it is. */
    private suspend fun readSettings(container: Container) {
        val now = Windows.state(container)
        windows.update { now.copy(installed = it?.installed) }
    }

    fun set(key: String, value: String) {
        // At once on the page; what the container says later is the truth.
        windows.update { it?.copy(settings = it.settings + (key to value)) }
        withContainer { container ->
            Windows.set(container, key, value)
            readSettings(container)
        }
    }

    fun setVersion(file: String, version: String) = withContainer { container ->
        Windows.setVersion(container, file, version)
        readSettings(container)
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
        readSettings(container)
    }

    fun removeDrive(letter: String) = withContainer { container ->
        Windows.setDrive(container, letter, null)
        readSettings(container)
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
