package org.barqos.apps

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.barqos.apps.ui.AppsTheme
import org.barqos.apps.ui.BrowserDialog

/** A page for the browser: it opens there, or the person reads how far the setup of the browser is, and the page opens at the end of it. */
class BrowserActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = intent.dataString
        lifecycleScope.launch {
            if (open(page)) return@launch finish()
            setContent { AppsTheme { BrowserDialog(Browser.state, onInstall = { SetupService.startBrowser(this@BrowserActivity) }, onClose = ::finish) } }
            Browser.state.first { it is State.On }
            open(page)
            finish()
        }
    }

    private suspend fun open(page: String?): Boolean = withContext(Dispatchers.IO) {
        runCatching { Browser.look(applicationContext)?.also { Browser.open(it, page) } }.getOrNull() != null
    }.also { if (it) Toast.makeText(this, getString(R.string.opening, Browser.NAME), Toast.LENGTH_SHORT).show() }
}
