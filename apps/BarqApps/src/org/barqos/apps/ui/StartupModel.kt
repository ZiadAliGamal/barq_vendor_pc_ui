package org.barqos.apps.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.barqos.apps.SelfStarter
import org.barqos.apps.StartApp
import org.barqos.apps.Startup
import org.barqos.apps.core.StartupList

class StartupModel(private val app: Application) : AndroidViewModel(app) {
    val list = MutableStateFlow(Startup.list(app))

    /** Null while they are being read. */
    val apps = MutableStateFlow<List<StartApp>?>(null)
    val selfStarters = MutableStateFlow<List<SelfStarter>?>(null)

    fun look() {
        list.value = Startup.list(app)
        viewModelScope.launch(Dispatchers.IO) { apps.value = Startup.apps(app) }
        viewModelScope.launch(Dispatchers.IO) { selfStarters.value = Startup.selfStarters(app) }
    }

    private fun change(new: List<StartupList.Entry>) {
        list.value = new
        Startup.save(app, new)
    }

    fun add(chosen: StartApp) {
        if (list.value.none { it.id == chosen.id }) change(list.value + StartupList.Entry(chosen.id, chosen.label))
    }

    fun set(entry: StartupList.Entry) = change(list.value.map { if (it.id == entry.id) entry else it })

    fun remove(id: String) = change(list.value.filterNot { it.id == id })

    fun setSelfStarter(name: String, isOn: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            Startup.setSelfStarter(app, name, isOn)
            selfStarters.value = Startup.selfStarters(app)
        }
    }
}
