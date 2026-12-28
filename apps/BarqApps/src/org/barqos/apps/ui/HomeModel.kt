package org.barqos.apps.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.material3.SnackbarHostState
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.barqos.apps.AddOn
import org.barqos.apps.Container
import org.barqos.apps.Containers
import org.barqos.apps.FontsActivity
import org.barqos.apps.Found
import org.barqos.apps.Google
import org.barqos.apps.Part
import org.barqos.apps.Program
import org.barqos.apps.Programs
import org.barqos.apps.R
import org.barqos.apps.Setup
import org.barqos.apps.SetupFailure
import org.barqos.apps.SetupService
import org.barqos.apps.SpeedActivity
import org.barqos.apps.State
import org.barqos.apps.WindowsActivity

/** What is being installed or removed now, and how much of that is done, 0 to 1. */
data class Busy(val packages: String, val done: Float)

class HomeModel(private val app: Application) : AndroidViewModel(app) {
    val states: StateFlow<Map<Part, State>> = Setup.states
    val installed = MutableStateFlow(emptySet<String>())
    val found = MutableStateFlow<List<Found>?>(null)
    val busy = MutableStateFlow<Busy?>(null)

    /** What Google knows this computer by; null until its services have run. */
    val number = MutableStateFlow<String?>(null)
    val size = MutableStateFlow<Long?>(null)
    val messages = SnackbarHostState()

    /** The installed programs for Mac: folder and name of each. */
    val macPrograms = MutableStateFlow<List<Pair<String, String>>>(emptyList())

    /** Set by the activity: what only it can open. */
    var onChooseFile: () -> Unit = {}
    var onChooseMacFile: () -> Unit = {}
    var onOpenTerminal: () -> Unit = {}

    private var searching: Job? = null

    init {
        viewModelScope.launch {
            var before: Map<Part, State> = emptyMap()
            states.collect { now ->
                if (now[Part.UBUNTU] is State.On && before[Part.UBUNTU] !is State.On) lookAtUbuntu()
                if (now.getValue(Part.MAC).isUsable && before[Part.MAC]?.isUsable != true) lookAtMac()
                before = now
            }
        }
    }

    /** What changed while the page was away. */
    fun look() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { Setup.look(app) }
            if (states.value.getValue(Part.MAC).isUsable) lookAtMac()
        }
    }

    private suspend fun barqMac(container: Container, vararg words: String) = withContext(Dispatchers.IO) {
        buildList { Containers.run(container.name, listOf("barq-mac", *words)) { add(it) } }
    }

    private fun lookAtMac() = withContainer { macPrograms.value = macProgramsOf(it) }

    private suspend fun macProgramsOf(container: Container) =
        barqMac(container, "list").map { it.split('\t') }.filter { it.size == 2 }.map { it[0] to it[1].trim() }

    /** One that could not be deleted is still in the list then. */
    fun removeMac(app: String) = withContainer { container ->
        barqMac(container, "remove", app)
        macPrograms.value = macProgramsOf(container)
        if (macPrograms.value.any { it.first == app }) throw SetupFailure("other")
    }

    fun chooseMacFile() = onChooseMacFile()

    fun turnOn(part: Part) = SetupService.start(app, part)

    fun stop() = Setup.stop()

    fun removeAll() {
        viewModelScope.launch {
            val failure = runCatching { Setup.remove(app) }.exceptionOrNull()
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (failure != null) return@launch messages.showSnackbar(app.failureText("other")).let {}
            installed.value = emptySet()
            size.value = null
        }
    }

    /** Runs [work] with the container; when the service does not play along, says so. */
    private fun withContainer(work: suspend (Container) -> Unit): Job = viewModelScope.launch {
        val failure = runCatching { withContext(Dispatchers.IO) { Setup.container() }?.let { work(it) } }.exceptionOrNull() ?: return@launch
        if (failure is kotlinx.coroutines.CancellationException) throw failure
        messages.showSnackbar(app.failureText((failure as? SetupFailure)?.reason ?: "service"))
    }

    private fun lookAtUbuntu() = withContainer { container ->
        installed.value = Programs.installed(container, Program.POPULAR.map { it.main })
        size.value = withContext(Dispatchers.IO) { Containers.sizeOf(container.name) }
    }

    fun search(text: String) {
        searching?.cancel()
        searching = withContainer { container ->
            found.value = null
            val results = Programs.search(container, text)
            installed.value += if (results.isEmpty()) emptySet() else Programs.installed(container, results.map { it.name })
            found.value = results
        }
    }

    fun change(name: String, packages: String, isInstall: Boolean) {
        if (busy.value != null) return
        busy.value = Busy(packages, 0f)
        withContainer { container ->
            Programs.change(app, container, packages, isInstall) { busy.value = Busy(packages, it) }
            installed.value = Programs.installed(container, (Program.POPULAR.map { it.main } + found.value.orEmpty().map { it.name }).distinct())
            viewModelScope.launch { messages.showSnackbar(app.getString(if (isInstall) R.string.installed_message else R.string.removed_message, name)) }
        }.invokeOnCompletion { busy.value = null }
    }

    fun chooseWindowsFile() = onChooseFile()

    fun openTerminal() = onOpenTerminal()

    fun openWindowsPage() = open(Intent(app, WindowsActivity::class.java))

    fun openFontsPage() = open(Intent(app, FontsActivity::class.java))

    fun openSpeedPage() = open(Intent(app, SpeedActivity::class.java))

    // ---- Google Play ----

    /** The terms of the file that they come from. */
    fun openTerms() = open(Intent(Intent.ACTION_VIEW, Uri.parse("https://developer.android.com/studio/terms")))

    fun openPlay() = app.packageManager.getLaunchIntentForPackage("com.android.vending")?.let(::open)

    fun lookAtNumber() {
        viewModelScope.launch(Dispatchers.IO) { number.value = Google.number(app) }
    }

    /** Google's own page for it, with the number ready to paste. */
    fun register() {
        app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(app.getString(R.string.google_register), number.value))
        open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/android/uncertified")))
    }

    fun removeAddOn(part: Part) {
        viewModelScope.launch {
            val failure = withContext(Dispatchers.IO) { runCatching { AddOn.of(part)?.remove(); Setup.look(app) }.exceptionOrNull() } ?: return@launch
            Log.w("BarqApps", "removing $part: $failure")
            messages.showSnackbar(app.failureText("service"))
        }
    }

    fun restart() = AddOn.restart(app)

    private fun open(intent: Intent) {
        runCatching { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
