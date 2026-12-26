package org.barqos.apps.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import kotlin.math.roundToInt
import org.barqos.apps.R
import org.barqos.apps.core.Answer
import org.barqos.apps.core.Host
import org.barqos.apps.core.Measure
import org.barqos.apps.core.Speeds

private val HOSTS = mapOf(Host.ANDROID to R.string.system_android, Host.ARM to R.string.system_arm)
private val PLAIN = mapOf(Host.UBUNTU to "Ubuntu", Host.WINDOWS to "Windows", Host.MAC to "Mac")
private val SHORT = PLAIN + mapOf(Host.ANDROID to "Android", Host.ARM to "ARM")

private val MEASURES = mapOf(
    Measure.SINGLE to R.string.test_single, Measure.MULTI to R.string.test_multi, Measure.MEMORY to R.string.test_memory, Measure.VIDEO to R.string.test_video,
    Measure.GRAPHICS to R.string.test_graphics, Measure.FILES to R.string.test_files, Measure.START to R.string.test_start,
)
private val UNITS = mapOf(
    Measure.SINGLE to R.string.unit_points, Measure.MULTI to R.string.unit_points, Measure.MEMORY to R.string.unit_speed, Measure.VIDEO to R.string.unit_frames,
    Measure.GRAPHICS to R.string.unit_frames, Measure.FILES to R.string.unit_speed, Measure.START to R.string.unit_starts,
)

private fun Context.nameOf(host: Host) = PLAIN[host] ?: getString(HOSTS.getValue(host))

/** 5.42, 34.1, 1,204: three digits that mean something. */
private fun numberText(value: Float): String =
    NumberFormat.getInstance().apply { maximumFractionDigits = if (value < 10) 2 else if (value < 100) 1 else 0 }.format(value)

private fun Context.valueText(measure: Measure, value: Float) = getString(UNITS.getValue(measure), numberText(value))

private fun roundPercent(part: Float): String = NumberFormat.getPercentInstance().format((part * 100).roundToInt() / 100.0)

/** The same work in every system, and what works in each. */
@Composable
fun SpeedPage(model: SpeedModel, hasBack: Boolean, onBack: () -> Unit) {
    val state by model.state.collectAsState()
    val context = LocalContext.current
    Scaffold(snackbarHost = { SnackbarHost(model.messages) }) { inner ->
        Box(Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()), Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 760.dp).padding(horizontal = 20.dp, vertical = 20.dp), Arrangement.spacedBy(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasBack) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.compare_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                        Text(stringResource(R.string.compare_intro), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Begin(state, model)
                val android = state.all[Host.ANDROID]
                if (android != null && state.all.values.any { it.speeds.isNotEmpty() }) {
                    if (state.running == null) Whole(state, android)
                    for (measure in Measure.entries.filter { it.isWork }) One(state, android, measure)
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        for (measure in Measure.entries.filterNot { it.isWork }) One(state, android, measure)
                        Text(stringResource(R.string.compare_extra), Modifier.padding(horizontal = 16.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    What(state)
                    if (state.running == null) TextButton({ model.copy(context.table(state, android)) }) { Text(stringResource(R.string.compare_copy)) }
                }
            }
        }
    }
}

@Composable
private fun Begin(state: SpeedState, model: SpeedModel) {
    val context = LocalContext.current
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(24.dp), MaterialTheme.colorScheme.surfaceContainerLow) {
        Box(Modifier.padding(20.dp)) {
            val host = state.running
            if (host == null) {
                val last = if (state.at == 0L) null else stringResource(R.string.compare_last, DateUtils.formatDateTime(context, state.at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL))
                val text = listOfNotNull(last, stringResource(R.string.compare_note)).joinToString("\n")
                TurnOn(text, if (state.at == 0L) R.string.compare_start else R.string.compare_again, state.hosts != null) { model.measure() }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.compare_running, context.nameOf(host)), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
                        Text(percentText(state.done), Modifier.padding(horizontal = 8.dp), MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                        TextButton({ model.stop() }) { Text(stringResource(R.string.stop)) }
                    }
                    Bar(state.done)
                }
            }
        }
    }
}

/** Everything that a program does, in one bar for each system. */
@Composable
private fun Whole(state: SpeedState, android: Speeds) = Card(R.string.compare_whole) {
    val parts = Host.entries.associateWith { host -> state.all[host]?.beside(android) }
    val most = parts.values.filterNotNull().maxOrNull() ?: 1f
    for (host in Host.entries) Line(host, parts[host], most, null, stateText(state, host))
}

@Composable
private fun One(state: SpeedState, android: Speeds, measure: Measure) = Card(MEASURES.getValue(measure)) {
    val context = LocalContext.current
    val parts = Host.entries.associateWith { host -> state.all[host]?.beside(android, measure) }
    val most = parts.values.filterNotNull().maxOrNull() ?: 1f
    for (host in Host.entries) Line(host, parts[host], most, state.all[host]?.speeds?.get(measure)?.let { context.valueText(measure, it) }, stateText(state, host))
}

/** Why a system has no number. */
@Composable
private fun stateText(state: SpeedState, host: Host): String = when {
    state.hosts != null && host !in state.hosts -> stringResource(R.string.compare_missing)
    state.running != null -> "…"
    else -> stringResource(R.string.compare_failed)
}

@Composable
private fun Card(@StringRes title: Int, content: @Composable () -> Unit) = Group(stringResource(title)) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) { content() }
}

/** A system's name, a bar as long as it is fast beside the fastest, and the numbers. */
@Composable
private fun Line(host: Host, part: Float?, most: Float, value: String?, otherwise: String) {
    val length by animateFloatAsState((part ?: 0f) / most, label = "length")
    Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(LocalContext.current.nameOf(host), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (part == null) {
                Text(otherwise, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            } else {
                if (value != null) Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Text(roundPercent(part), Modifier.widthIn(min = 48.dp), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, style = MaterialTheme.typography.titleSmall)
            }
        }
        Box(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) {
            if (part != null) Box(Modifier.fillMaxWidth(length.coerceIn(0.012f, 1f)).fillMaxHeight().background(MaterialTheme.colorScheme.primary, CircleShape))
        }
    }
}

// ---- what works ----

private val KINDS = listOf("64", "32", "files", "sound", "opengl", "vulkan", "directx9", "directx11", "directx12")
private val KIND_TEXTS = mapOf("64" to R.string.works_64, "32" to R.string.works_32, "files" to R.string.works_files, "sound" to R.string.works_sound)
private val KIND_NAMES = mapOf("opengl" to "OpenGL", "vulkan" to "Vulkan", "directx9" to "DirectX 9", "directx11" to "DirectX 11", "directx12" to "DirectX 12")

/** What else the answer of a system hangs on: the sound of Windows and Mac programs goes through Ubuntu's. */
private fun SpeedState.answerOf(host: Host, kind: String): Answer? {
    val own = all[host]?.works?.get(kind) ?: return null
    val below = if (kind == "sound" && (host == Host.WINDOWS || host == Host.MAC)) all[Host.UBUNTU]?.works?.get(kind) else null
    return if (below == Answer.NO) below else own
}

@Composable
private fun What(state: SpeedState) = Group(stringResource(R.string.works_title), stringResource(R.string.works_intro)) {
    val hosts = Host.entries.filter { state.all[it]?.works?.isNotEmpty() == true }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f))
            for (host in hosts) {
                Text(SHORT.getValue(host), Modifier.width(COLUMN), MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1, style = MaterialTheme.typography.labelSmall)
            }
        }
        for (kind in KINDS) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Text(KIND_TEXTS[kind]?.let { stringResource(it) } ?: KIND_NAMES.getValue(kind), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                for (host in hosts) Box(Modifier.width(COLUMN), Alignment.Center) { state.answerOf(host, kind)?.let { Mark(host, it) } }
            }
        }
        if (KINDS.any { kind -> hosts.any { state.answerOf(it, kind) == Answer.SLOW } }) {
            Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(Icons.Rounded.HourglassBottom, null, Modifier.size(16.dp), MaterialTheme.colorScheme.tertiary)
                Text(stringResource(R.string.works_slow), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun Mark(host: Host, answer: Answer) {
    val (icon, text, color) = when (answer) {
        Answer.YES -> Triple(Icons.Rounded.CheckCircle, R.string.works_yes, MaterialTheme.colorScheme.primary)
        Answer.SLOW -> Triple(Icons.Rounded.HourglassBottom, R.string.works_slow, MaterialTheme.colorScheme.tertiary)
        Answer.NO -> Triple(Icons.Rounded.RemoveCircleOutline, R.string.works_no, MaterialTheme.colorScheme.outline)
    }
    Icon(icon, "${SHORT.getValue(host)}: ${stringResource(text)}", Modifier.size(20.dp), color)
}

private val COLUMN = 56.dp

/** The page as text, for a message or a report. */
private fun Context.table(state: SpeedState, android: Speeds): String = buildString {
    appendLine(getString(R.string.compare_title) + " · " + DateUtils.formatDateTime(this@table, state.at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR))
    fun part(value: Float?) = value?.let { roundPercent(it) } ?: "–"
    val hosts = Host.entries.filter { it in state.all }
    appendLine("\n" + getString(R.string.compare_whole))
    for (host in hosts) appendLine("  ${nameOf(host)}: ${part(state.all[host]?.beside(android))}")
    for (measure in Measure.entries) {
        appendLine("\n" + getString(MEASURES.getValue(measure)))
        for (host in hosts) state.all[host]?.speeds?.get(measure)?.let { appendLine("  ${nameOf(host)}: ${valueText(measure, it)} · ${part(state.all[host]?.beside(android, measure))}") }
    }
    appendLine("\n" + getString(R.string.works_title))
    for (kind in KINDS) {
        val answers = hosts.mapNotNull { host -> state.answerOf(host, kind)?.let { "${SHORT.getValue(host)} " + mapOf(Answer.YES to "✓", Answer.SLOW to "~", Answer.NO to "✗").getValue(it) } }
        appendLine("  ${KIND_TEXTS[kind]?.let(::getString) ?: KIND_NAMES.getValue(kind)}: ${answers.joinToString("  ")}")
    }
}
