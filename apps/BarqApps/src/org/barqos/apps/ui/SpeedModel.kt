package org.barqos.apps.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.barqos.apps.R
import org.barqos.apps.Speed
import org.barqos.apps.core.Host
import org.barqos.apps.core.Speeds
import org.barqos.apps.core.SpeedsText

/** [hosts] are those that are turned on, null until that is known; [at] is when [all] was measured, 0 for never. */
data class SpeedState(
    val hosts: List<Host>? = null,
    val all: Map<Host, Speeds> = emptyMap(),
    val at: Long = 0,
    val running: Host? = null,
    val done: Float = 0f,
)

class SpeedModel(private val app: Application) : AndroidViewModel(app) {
    private val kept = app.getSharedPreferences("speed", Context.MODE_PRIVATE)
    val state = MutableStateFlow(SpeedState(all = SpeedsText.read(kept.getString("all", "").orEmpty()), at = kept.getLong("at", 0)))
    val messages = SnackbarHostState()
    private var speed: Speed? = null

    fun look() {
        if (state.value.running != null) return
        viewModelScope.launch {
            val hosts = withContext(Dispatchers.IO) { Speed(app).hosts() }
            state.update { it.copy(hosts = hosts) }
        }
    }

    fun measure() {
        if (state.value.running != null) return
        val its = Speed(app).also { speed = it }
        viewModelScope.launch {
            val hosts = withContext(Dispatchers.IO) { its.hosts() }.ifEmpty { return@launch }
            val before = state.value
            state.value = SpeedState(hosts, running = hosts.first())
            for ((number, host) in hosts.withIndex()) {
                var lines = 0
                state.update { it.copy(running = host, all = it.all + (host to Speeds()), done = number.toFloat() / hosts.size) }
                runCatching {
                    its.measure(host) { line ->
                        if (!line.startsWith("@")) return@measure
                        lines++
                        val part = (lines.toFloat() / Speed.linesOf(host)).coerceAtMost(1f)
                        state.update { now -> now.copy(all = now.all + (host to now.all.getValue(host).with(line)), done = (number + part) / hosts.size) }
                    }
                }
                if (speed !== its) return@launch run { state.value = before.copy(hosts = hosts) }
            }
            val now = System.currentTimeMillis()
            state.update { it.copy(running = null, at = now) }
            kept.edit().putString("all", SpeedsText.of(state.value.all)).putLong("at", now).apply()
        }
    }

    /** What was measured before comes back. */
    fun stop() {
        val its = speed ?: return
        speed = null
        viewModelScope.launch(Dispatchers.IO) { its.stop() }
    }

    fun copy(text: String) {
        app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(app.getString(R.string.compare_title), text))
        viewModelScope.launch { messages.showSnackbar(app.getString(R.string.compare_copied)) }
    }

    override fun onCleared() = stop()
}
