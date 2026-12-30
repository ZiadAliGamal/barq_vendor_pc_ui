package org.barqos.apps

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import java.io.File
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The browser of the system: Google Chrome for Linux, in the Ubuntu part. Google does not let anybody hand it on, so every computer gets it
 * from Google by itself, together with Ubuntu, as soon as there is a connection. Its icon on the desktop (BarqBrowser) and every link in
 * Android's apps come to BrowserActivity, which opens it.
 */
object Browser {
    const val NAME = "Google Chrome"
    private const val PACKAGE = "google-chrome-stable"
    private const val TAG = "BarqApps"
    private const val JOB = 1
    const val PICTURE_JOB = 2
    private const val AGAIN_MS = 60_000L

    /** Ubuntu's part of a setup that brings both, by what each of them downloads and does. */
    private const val UBUNTU_PART = 0.75f

    private val known = MutableStateFlow<State>(State.Looking)
    val state: StateFlow<State> = known

    private fun preferences(context: Context) = context.getSharedPreferences("browser", Context.MODE_PRIVATE)

    /** Whether it can open. Starts the container when Ubuntu is there. Blocks. */
    fun look(context: Context): Container? {
        Setup.look(context)
        val container = if (Setup.states.value[Part.UBUNTU]?.opensPrograms == true) Setup.container() else null
        var isThere = false
        if (container != null) {
            Containers.start(context, container.name)
            Containers.run(container.name, listOf("sh", "-c", "command -v $PACKAGE")) { if (it.endsWith("/$PACKAGE")) isThere = true }
        }
        changed(context, isThere)
        if (known.value !is State.Working) known.value = if (isThere) State.On else (known.value as? State.Failed) ?: State.Off
        return container.takeIf { isThere }
    }

    /** [page] is a web address, or null for its first page. Blocks. */
    fun open(container: Container, page: String?) {
        // Nothing but an address: no app may give it options.
        val words = listOfNotNull(PACKAGE, page?.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) })
        Containers.open(container.name, words)
    }

    /** Ubuntu, when it is not there, and then the browser. In SetupService. */
    suspend fun bring(context: Context) {
        known.value = State.Working("prepare", 0f)
        val result = runCatching {
            withContext(Dispatchers.IO) { Setup.look(context) }
            val needsUbuntu = Setup.states.value[Part.UBUNTU]?.opensPrograms != true
            val before = if (needsUbuntu) UBUNTU_PART else 0f
            if (needsUbuntu) {
                val following = CoroutineScope(Dispatchers.Default).launch {
                    Setup.states.map { it.getValue(Part.UBUNTU) }.filterIsInstance<State.Working>().collect { known.value = State.Working(it.step, it.done * before) }
                }
                try {
                    Setup.turnOn(context, Part.UBUNTU)
                } finally {
                    following.cancel()
                }
                when (val end = Setup.states.value.getValue(Part.UBUNTU)) {
                    is State.On -> {}
                    is State.Failed -> throw SetupFailure(end.reason)
                    else -> throw SetupFailure("stopped")
                }
            }
            known.value = State.Working("packages", before)
            val container = withContext(Dispatchers.IO) { Setup.container()?.also { Containers.start(context, it.name) } } ?: throw SetupFailure("service")
            Programs.change(context, container, PACKAGE, isInstall = true) { known.value = State.Working("packages", before + it * (1 - before)) }
        }
        val failure = result.exceptionOrNull()
        if (failure != null) Log.w(TAG, "the browser: $failure") else changed(context, isThere = true)
        known.value = if (failure == null) State.On else State.Failed((failure as? SetupFailure)?.reason ?: "service")
    }

    /** It came or went, here or on the App center's own page. */
    fun changed(context: Context, isThere: Boolean) {
        preferences(context).edit().putBoolean("isThere", isThere).apply { if (isThere) putBoolean("brought", true) }.apply()
        runCatching { paint(context) }.onFailure { Log.w(TAG, "the picture: $it") }
    }

    fun concerns(packages: String) = PACKAGE in packages.split(' ')

    // ---- its picture ----

    private fun picture(context: Context) = File(context.filesDir, "chrome.png")

    /** From Google as well, which does not let others hand on its marks. Blocks. */
    fun getPicture(context: Context) {
        val part = File(context.cacheDir, "chrome.part")
        for (url in PICTURES) {
            runCatching { Network.download(url, part, Containers.Stopper()) {} }.onFailure { Log.w(TAG, "$url: $it") }
            if (BitmapFactory.decodeFile(part.path) != null && part.renameTo(picture(context))) return paint(context)
        }
        throw SetupFailure("offline")
    }

    /**
     * The desktop shows the picture of this shortcut for the browser (Chrome.java there): pale until it can open. The desktop looks again when
     * something about the app has changed, so a part of it that does nothing is turned on or off.
     */
    @Synchronized private fun paint(context: Context) {
        val logo = BitmapFactory.decodeFile(picture(context).path) ?: return
        val isThere = preferences(context).getBoolean("isThere", false)
        val now = "$isThere ${Build.VERSION.INCREMENTAL}"
        if (preferences(context).getString("painted", null) == now) return
        val icon = Bitmap.createBitmap(ICON, ICON, Bitmap.Config.ARGB_8888)
        val edge = ICON * (1 - LOGO) / 2
        Canvas(icon).apply {
            drawColor(Color.WHITE)
            drawBitmap(logo, null, RectF(edge, edge, ICON - edge, ICON - edge), Paint(Paint.FILTER_BITMAP_FLAG).apply { if (!isThere) alpha = PALE })
        }
        val open = Intent(context, BrowserActivity::class.java).setAction(Intent.ACTION_VIEW)
        context.getSystemService(ShortcutManager::class.java).dynamicShortcuts =
            listOf(ShortcutInfo.Builder(context, "browser").setShortLabel(NAME).setIcon(Icon.createWithAdaptiveBitmap(icon)).setIntent(open).build())
        val signal = ComponentName("org.barqos.browser", "org.barqos.browser.PictureChanged")
        val isOn = context.packageManager.getComponentEnabledSetting(signal) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        context.packageManager.setComponentEnabledSetting(signal,
            if (isOn) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        preferences(context).edit().putString("painted", now).apply()
    }

    private val PICTURES = listOf("https://www.gstatic.com/images/branding/product/2x/chrome_96dp.png",
        "https://www.google.com/chrome/static/images/favicons/android-icon-192x192.png")

    /** Pixels of an adaptive icon, how much of it the picture takes, and how much of that is seen before the browser is there. */
    private const val ICON = 432
    private const val LOGO = 0.46f
    private const val PALE = 90

    /**
     * Once for every computer, without a question: it is a part of the system that cannot come with it. After that it is the person's; one that
     * they removed stays away. Not over a connection that costs money: there a click on its icon gets it.
     */
    fun arrange(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (picture(context).exists()) runCatching { paint(context) }.onFailure { Log.w(TAG, "the picture: $it") }
        else jobs.schedule(JobInfo.Builder(PICTURE_JOB, ComponentName(context, BrowserJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setBackoffCriteria(AGAIN_MS, JobInfo.BACKOFF_POLICY_LINEAR).build())
        if (preferences(context).getBoolean("brought", false) || context.getSystemService(UserManager::class.java)?.isAdminUser != true) return
        val job = JobInfo.Builder(JOB, ComponentName(context, BrowserJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .setBackoffCriteria(AGAIN_MS, JobInfo.BACKOFF_POLICY_LINEAR).build()
        jobs.schedule(job)
    }

    /** The first setup is over, and this is not the system on the USB stick, which keeps everything in memory. Blocks. */
    fun mayBring(context: Context): Boolean? = when {
        Settings.Secure.getInt(context.contentResolver, "user_setup_complete", 0) != 1 -> null
        runCatching { Installer.addons() }.exceptionOrNull()?.let { (it as? Refused)?.code == "not_installed" } == true -> false
        else -> look(context) == null
    }
}

/** Waits for a connection and for the end of the first setup. */
class BrowserJob : JobService() {
    override fun onStartJob(job: JobParameters): Boolean {
        if (job.jobId == Browser.PICTURE_JOB) {
            thread { jobFinished(job, runCatching { Browser.getPicture(this) }.isFailure) }
            return true
        }
        thread {
            val may = runCatching { Browser.mayBring(this) }.onFailure { Log.w("BarqApps", "the browser: $it") }.getOrNull()
            if (may == true) runCatching { SetupService.startBrowser(this, isQuiet = true) }.onFailure { Log.w("BarqApps", "the browser: $it") }
            jobFinished(job, may == null)
        }
        return true
    }

    override fun onStopJob(job: JobParameters) = true
}
