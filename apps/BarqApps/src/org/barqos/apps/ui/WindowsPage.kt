package org.barqos.apps.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale
import org.barqos.apps.Drive
import org.barqos.apps.Part
import org.barqos.apps.R
import org.barqos.apps.State
import org.barqos.apps.WindowsState

/** Settings for Windows programs, in the manner of the system's own pages. */
@Composable
fun WindowsPage(model: WindowsModel, hasBack: Boolean, onBack: () -> Unit) {
    val states by model.states.collectAsState()
    val windows by model.windows.collectAsState()
    val isBusy by model.isBusy.collectAsState()
    val state = states.getValue(Part.WINDOWS)
    Scaffold(snackbarHost = { SnackbarHost(model.messages) }) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 760.dp).padding(horizontal = 20.dp, vertical = 20.dp), Arrangement.spacedBy(24.dp)) {
                    Title(hasBack, onBack)
                    when {
                        state is State.Looking -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        state.isUsable -> windows?.let { Sections(model, it, state) } ?: LinearProgressIndicator(Modifier.fillMaxWidth())
                        else -> Card {
                            when (state) {
                                is State.Working -> Working(state, model::stopSetup)
                                is State.Failed -> TurnOn(LocalContext.current.failureText(state.reason), R.string.try_again, !isElsewhere(states), isError = true, model::turnOn)
                                else -> TurnOn(stringResource(R.string.windows_size), R.string.turn_on, !isElsewhere(states), onClick = model::turnOn)
                            }
                        }
                    }
                }
            }
            if (isBusy && windows != null) LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp))
        }
    }
}

/** One thing at a time is turned on. */
private fun isElsewhere(states: Map<Part, State>) = states.any { (part, state) -> part != Part.WINDOWS && state is State.Working }

@Composable
private fun Title(hasBack: Boolean, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (hasBack) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
        Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.windows_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.windows_intro), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) =
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(24.dp), MaterialTheme.colorScheme.surfaceContainerLow) { Box(Modifier.padding(20.dp)) { content() } }

@Composable
private fun Sections(model: WindowsModel, windows: WindowsState, state: State) {
    if (state == State.Old) Card { TurnOn(stringResource(R.string.windows_old), R.string.update, isEnabled = true, onClick = model::turnOn) }
    if (state is State.Failed) Card { TurnOn(LocalContext.current.failureText(state.reason), R.string.try_again, isEnabled = true, isError = true, model::turnOn) }
    General(model, windows)
    Display(model, windows)
    Games(model, windows)
    Installed(model, windows)
    Drives(model, windows.drives)
    Libraries(model, windows.parts)
    Group(stringResource(R.string.windows_tools)) {
        ActionRow(stringResource(R.string.windows_registry), stringResource(R.string.windows_registry_about)) { model.open("tool", "registry") }
        ActionRow(stringResource(R.string.windows_tasks), stringResource(R.string.windows_tasks_about)) { model.open("tool", "tasks") }
        ActionRow(stringResource(R.string.windows_prompt), stringResource(R.string.windows_prompt_about)) { model.open("tool", "prompt") }
    }
    Reset(model)
}

/** A setting with a fixed list of answers. */
@Composable
private fun Setting(model: WindowsModel, windows: WindowsState, key: String, title: Int, choices: List<Choice>, hint: Int? = null) =
    ChoiceRow(stringResource(title), choices, windows.settings[key].orEmpty(), hint?.let { stringResource(it) }) { model.set(key, it) }

@Composable
private fun OnOff(model: WindowsModel, windows: WindowsState, key: String, title: Int, about: Int?) =
    SwitchRow(stringResource(title), about?.let { stringResource(it) }, windows.settings[key] == "on") { model.set(key, if (it) "on" else "off") }

private val VERSIONS = listOf(
    Choice("win11", "Windows 11"), Choice("win10", "Windows 10"), Choice("win81", "Windows 8.1"), Choice("win8", "Windows 8"), Choice("win7", "Windows 7"),
    Choice("vista", "Windows Vista"), Choice("xp", "Windows XP"),
)

/** Languages with programs of their own; others can still be the system's. */
private val LANGUAGES = listOf(
    "ar_EG", "en_US", "fr_FR", "de_DE", "es_ES", "it_IT", "pt_BR", "tr_TR", "fa_IR", "ur_PK", "he_IL", "ru_RU", "uk_UA", "pl_PL", "nl_NL", "id_ID",
    "vi_VN", "th_TH", "hi_IN", "zh_CN", "zh_TW", "ja_JP", "ko_KR",
)

private fun languages(auto: String) = listOf(Choice("auto", auto)) + LANGUAGES.map { name ->
    val locale = Locale.forLanguageTag(name.replace('_', '-'))
    // Two kinds of Chinese and no other pair: the country only says something there.
    Choice(name, (if (locale.language == "zh") locale.getDisplayName(locale) else locale.getDisplayLanguage(locale)).replaceFirstChar { it.titlecase(locale) })
}

@Composable
private fun General(model: WindowsModel, windows: WindowsState) = Group(stringResource(R.string.windows_general)) {
    Setting(model, windows, "version", R.string.windows_version, VERSIONS, R.string.windows_version_hint)
    Setting(model, windows, "language", R.string.windows_language, languages(stringResource(R.string.as_system)))
    Setting(model, windows, "codepage", R.string.windows_codepage, languages(stringResource(R.string.as_programs)), R.string.windows_codepage_hint)
    OnOff(model, windows, "sound", R.string.windows_sound, null)
}

@Composable
private fun Display(model: WindowsModel, windows: WindowsState) = Group(stringResource(R.string.windows_display)) {
    val system = windows.settings["system-scale"].orEmpty()
    val scales = listOf(Choice("auto", stringResource(R.string.as_system_percent, system))) + listOf(100, 125, 150, 175, 200, 250, 300).map { Choice("$it", "$it%") }
    Setting(model, windows, "scale", R.string.windows_scale, scales, R.string.windows_new_start)
    val looks = listOf(Choice("auto", stringResource(R.string.as_system)), Choice("light", stringResource(R.string.light)), Choice("dark", stringResource(R.string.dark)))
    Setting(model, windows, "look", R.string.windows_look, looks, R.string.windows_new_start)
    val edges = listOf(
        Choice("rgb", stringResource(R.string.edges_rgb)), Choice("bgr", stringResource(R.string.edges_bgr)), Choice("gray", stringResource(R.string.edges_gray)),
        Choice("off", stringResource(R.string.off)),
    )
    Setting(model, windows, "smoothing", R.string.windows_edges, edges)
    val desktops = listOf(Choice("off", stringResource(R.string.off))) +
        listOf("1024x768", "1280x720", "1366x768", "1600x900", "1920x1080").map { Choice(it, it.replace("x", " × ")) }
    Setting(model, windows, "desktop", R.string.windows_desktop, desktops, R.string.windows_desktop_hint)
}

@Composable
private fun Games(model: WindowsModel, windows: WindowsState) = Group(stringResource(R.string.windows_games)) {
    val ways = listOf(Choice("auto", stringResource(R.string.direct3d_auto)), Choice("opengl", stringResource(R.string.direct3d_opengl)))
    Setting(model, windows, "direct3d", R.string.windows_direct3d, ways, R.string.windows_direct3d_hint)
    OnOff(model, windows, "fps", R.string.windows_fps, null)
    val limits = listOf(Choice("0", stringResource(R.string.no_limit))) + listOf(30, 60, 75, 120, 144, 165, 240).map { Choice("$it", "$it") }
    Setting(model, windows, "limit", R.string.windows_limit, limits, R.string.windows_limit_hint)
    OnOff(model, windows, "grab", R.string.windows_grab, R.string.windows_grab_hint)
    ActionRow(stringResource(R.string.windows_controllers), stringResource(R.string.windows_controllers_about)) { model.open("tool", "controllers") }
}

@Composable
private fun Installed(model: WindowsModel, windows: WindowsState) {
    Group(stringResource(R.string.windows_programs), stringResource(R.string.windows_limits)) {
        ActionRow(stringResource(R.string.open_file), stringResource(R.string.windows_hint)) { model.chooseFile() }
        if (windows.installed == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp))
        for (program in windows.installed.orEmpty()) ButtonRow(program.name, null, stringResource(R.string.remove)) { model.open("remove", program.id) }
    }
    if (windows.programs.isEmpty()) return
    Group(stringResource(R.string.windows_single), stringResource(R.string.windows_single_hint)) {
        val choices = listOf(Choice("default", stringResource(R.string.as_above))) + VERSIONS
        for (program in windows.programs) ChoiceRow(program.name, choices, program.version) { model.setVersion(program.file, it) }
    }
}

@Composable
private fun Drives(model: WindowsModel, drives: List<Drive>) = Group(stringResource(R.string.windows_drives), stringResource(R.string.windows_drives_hint)) {
    for (drive in drives) {
        val about = when (drive.letter) {
            "C" -> stringResource(R.string.drive_windows)
            "Z" -> stringResource(R.string.drive_all)
            else -> drive.shown?.let { if (it.isEmpty()) stringResource(R.string.drive_files) else stringResource(R.string.drive_folder, it) } ?: drive.folder
        }
        if (drive.letter in "CZ") TextRow("${drive.letter}:", about) else ButtonRow("${drive.letter}:", about, stringResource(R.string.remove)) { model.removeDrive(drive.letter) }
    }
    ActionRow(stringResource(R.string.drive_add), stringResource(R.string.drive_add_about)) { model.addDrive() }
}

private val PARTS = mapOf(
    "dotnet" to R.string.part_dotnet, "net10" to R.string.part_net10, "web" to R.string.part_web, "vc2022" to R.string.part_vc2022, "vc2013" to R.string.part_vc2013, "vc2012" to R.string.part_vc2012,
    "vc2010" to R.string.part_vc2010, "vc2008" to R.string.part_vc2008, "vc2005" to R.string.part_vc2005, "directx" to R.string.part_directx, "vulkan" to R.string.part_vulkan,
)

@Composable
private fun Libraries(model: WindowsModel, parts: Map<String, Boolean>) = Group(stringResource(R.string.windows_libraries), stringResource(R.string.windows_libraries_hint)) {
    for ((name, title) in PARTS) {
        val text = when {
            parts[name] == true -> R.string.part_there
            name == "vulkan" -> R.string.part_vulkan_missing
            else -> R.string.part_missing
        }
        TextRow(stringResource(title), stringResource(text))
    }
}

@Composable
private fun Reset(model: WindowsModel) {
    var isAsking by remember { mutableStateOf(false) }
    Group(stringResource(R.string.windows_trouble)) {
        ActionRow(stringResource(R.string.windows_stop), stringResource(R.string.windows_stop_about)) { model.stopAll() }
        ActionRow(stringResource(R.string.windows_repair), stringResource(R.string.windows_repair_about)) { model.turnOn() }
        ActionRow(stringResource(R.string.windows_erase), stringResource(R.string.windows_erase_about)) { isAsking = true }
    }
    if (!isAsking) return
    Question(stringResource(R.string.windows_erase_title), stringResource(R.string.windows_erase_text), stringResource(R.string.windows_erase), { isAsking = false }) {
        isAsking = false
        model.erase()
    }
}
