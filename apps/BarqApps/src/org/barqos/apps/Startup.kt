package org.barqos.apps

import android.app.ActivityManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.IBinder
import android.os.Process
import android.util.Log
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.barqos.apps.core.StartupList

/** An app of the start menu: [id] is an activity, or the entry of a program for Ubuntu, Windows or Mac. */
class StartApp(val id: String, val label: String, val icon: Drawable?)

/** An installed app that asks the system to wake it at every start; or a Windows program that asks Windows for that, after [Startup.WINDOWS]. */
class SelfStarter(val packageName: String, val label: String, val icon: Drawable?, val isOn: Boolean)

/** What opens when a person signs in: each account has its own list. */
object Startup {
    private const val TAG = "BarqApps"

    /** The part of the system that shows the windows of the container's programs, and has an entry for each of them. */
    private const val PROGRAMS = "org.lineageos.pcwayland"
    private const val ENTRY = "entry:"

    const val WINDOWS = "windows:"

    /** Then the entry: how that part of the system names the window of one of these programs. */
    private const val WINDOW_OF = "$PROGRAMS.app:"

    private fun preferences(context: Context) = context.getSharedPreferences("startup", Context.MODE_PRIVATE)
    fun list(context: Context): List<StartupList.Entry> = StartupList.of(preferences(context).getString("list", "").orEmpty())
    fun save(context: Context, list: List<StartupList.Entry>) = preferences(context).edit().putString("list", StartupList.text(list)).apply()

    /** Everything in the start menu. Blocks. */
    fun apps(context: Context): List<StartApp> {
        val launcher = context.getSystemService(LauncherApps::class.java)
        val density = context.resources.displayMetrics.densityDpi
        val apps = launcher.getActivityList(null, Process.myUserHandle()).filter { it.componentName.packageName != PROGRAMS }
            .map { StartApp(it.componentName.flattenToString(), it.label.toString(), it.getIcon(density)) }
        val query = LauncherApps.ShortcutQuery().setPackage(PROGRAMS)
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        val programs = runCatching { launcher.getShortcuts(query, Process.myUserHandle()) }.onFailure { Log.w(TAG, "programs: $it") }.getOrNull().orEmpty()
            .distinctBy { it.id }.filter { it.isEnabled }
            .map { StartApp(ENTRY + it.id, (it.shortLabel ?: it.id).toString(), runCatching { launcher.getShortcutIconDrawable(it, density) }.getOrNull()) }
        return (apps + programs).sortedBy { it.label.lowercase() }
    }

    // ---- those that start by themselves ----

    private fun receivers(context: Context) = listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_LOCKED_BOOT_COMPLETED).flatMap {
        context.packageManager.queryBroadcastReceivers(Intent(it), PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE)
    }.map { it.activityInfo }.filter { it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM == 0 }.distinctBy { it.name + it.packageName }

    private fun isOn(context: Context, info: android.content.pm.ActivityInfo) =
        when (context.packageManager.getComponentEnabledSetting(ComponentName(info.packageName, info.name))) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> info.enabled
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> false
        }

    /** Only apps that the person installed: the system's own have their reasons. Blocks. */
    fun selfStarters(context: Context): List<SelfStarter> = receivers(context).groupBy { it.packageName }.map { (name, all) ->
        val app = all.first().applicationInfo
        SelfStarter(name, app.loadLabel(context.packageManager).toString(), app.loadIcon(context.packageManager), all.any { isOn(context, it) })
    }.plus(windowsStarters(context)).sortedBy { it.label.lowercase() }

    /** The container with the Windows programs, started. Null without them. */
    private fun windows(context: Context): Container? {
        Setup.look(context)
        if (Setup.states.value[Part.WINDOWS]?.opensPrograms != true) return null
        return Setup.container()?.also { Containers.start(context, it.name) }
    }

    private fun windowsStarters(context: Context): List<SelfStarter> = runCatching {
        val icon = context.getDrawable(R.drawable.ic_windows)?.apply { setTint(context.getColor(android.R.color.system_accent1_600)) }
        windows(context)?.let { Windows.starters(it) }.orEmpty().map { (name, isOn) -> SelfStarter(WINDOWS + name, name, icon, isOn) }
    }.onFailure { Log.w(TAG, "Windows: $it") }.getOrDefault(emptyList())

    /** What Windows does when a person signs in. Blocks. */
    fun beginWindows(context: Context) {
        runCatching { windows(context)?.let { Windows.tellSystem(context, it); Windows.begin(it) } }.onFailure { Log.w(TAG, "Windows: $it") }
    }

    fun setSelfStarter(context: Context, packageName: String, isOn: Boolean) {
        if (packageName.startsWith(WINDOWS)) {
            runCatching { windows(context)?.let { Windows.setStarter(it, packageName.removePrefix(WINDOWS), isOn) } }.onFailure { Log.w(TAG, "$packageName: $it") }
            return
        }
        val state = if (isOn) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        for (info in receivers(context).filter { it.packageName == packageName }) {
            runCatching { context.packageManager.setComponentEnabledSetting(ComponentName(info.packageName, info.name), state, PackageManager.DONT_KILL_APP) }
                .onFailure { Log.w(TAG, "${info.name}: $it") }
        }
    }

    // ---- at the start ----

    private fun tasks(context: Context): List<ActivityManager.RunningTaskInfo> {
        @Suppress("DEPRECATION")
        return context.getSystemService(ActivityManager::class.java).getRunningTasks(100).orEmpty()
    }

    /** Of the container: for Ubuntu, Windows or Mac. */
    fun isProgram(entry: StartupList.Entry) = entry.id.startsWith(ENTRY)

    /** Opens one of the list, and puts its window away when it is to work in the background. */
    suspend fun open(context: Context, entry: StartupList.Entry) {
        val launcher = context.getSystemService(LauncherApps::class.java)
        val before = tasks(context).map { it.taskId }.toSet()
        val isProgram = isProgram(entry)
        if (isProgram) {
            launcher.startShortcut(PROGRAMS, entry.id.removePrefix(ENTRY), null, null, Process.myUserHandle())
        } else {
            launcher.startMainActivity(ComponentName.unflattenFromString(entry.id) ?: return, Process.myUserHandle(), null, null)
        }
        if (!entry.isHidden) return delay(BETWEEN_MS)
        val owner = if (isProgram) PROGRAMS else entry.id.substringBefore('/')
        // The window of a program that opened before this one may still come: it is not the one to put away.
        val others = list(context).filter { it.id != entry.id }.map { WINDOW_OF + it.id.removePrefix(ENTRY) }.toSet()
        // A program of the container may start the container first, and a slow computer needs its time for that.
        repeat(if (isProgram) PROGRAM_TRIES else APP_TRIES) {
            delay(TRY_MS)
            val task = tasks(context).firstOrNull {
                it.taskId !in before && it.baseActivity?.packageName == owner && it.numActivities > 0 && isWindow(it) && it.baseIntent.identifier !in others
            } ?: return@repeat
            return putAway(context, task.taskId)
        }
    }

    /** What opens a program goes away at once; its window is the one to wait for. */
    private fun isWindow(task: ActivityManager.RunningTaskInfo) = task.topActivity?.className?.endsWith(".LaunchActivity") != true

    /**
     * The taskbar minimizes it, as with a click on its icon. A window that is still opening comes to the front once more after that, so
     * this goes on until it stays away.
     */
    private suspend fun putAway(context: Context, id: Int) {
        var wasShown = false
        var away = 0
        repeat(PUT_AWAY_TRIES) {
            val task = tasks(context).firstOrNull { it.taskId == id } ?: return
            if (isShown(task)) {
                wasShown = true
                away = 0
                context.sendBroadcast(Intent(MINIMIZE).setPackage(TASKBAR).putExtra(MINIMIZE_TASK, id))
            } else if (wasShown && ++away == 2) {
                return
            }
            delay(PUT_AWAY_MS)
        }
        Log.w(TAG, "window $id did not go away")
    }

    // Not in the SDK by this name.
    private fun isShown(task: ActivityManager.RunningTaskInfo) = runCatching { task.javaClass.getField("isVisible").getBoolean(task) }.getOrDefault(true)

    /** packages/apps/Launcher3, MinimizeReceiver. */
    private const val TASKBAR = "com.android.launcher3"
    private const val MINIMIZE = "org.barqos.launcher.action.MINIMIZE"
    private const val MINIMIZE_TASK = "org.barqos.launcher.extra.TASK"
    private const val PUT_AWAY_TRIES = 60
    private const val PUT_AWAY_MS = 700L

    private const val BETWEEN_MS = 1_200L
    private const val TRY_MS = 400L
    private const val APP_TRIES = 40
    private const val PROGRAM_TRIES = 750
}

/** The person signed in: every account gets this when its files are open. */
class StartupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        context.startService(Intent(context, StartupService::class.java))
        val result = goAsync()
        thread {
            Defaults.keep(context)
            runCatching { Digits.onLanguage(context, isNew = false) }.onFailure { Log.w("BarqApps", "digits: $it") }
            result.finish()
        }
    }
}

class StartupService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (job == null) job = scope.launch {
            // The desktop first.
            delay(DESKTOP_MS)
            // Those that need nothing of what is brought up to date do not wait for it, which can take minutes.
            val (programs, apps) = withContext(Dispatchers.IO) { Startup.list(this@StartupService) }.filter { it.isOn }.partition { Startup.isProgram(it) }
            open(apps)
            bringUpToDate()
            open(programs)
            Browser.arrange(this@StartupService)
            withContext(Dispatchers.IO) { Startup.beginWindows(this@StartupService) }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private suspend fun open(entries: List<StartupList.Entry>) {
        for (entry in entries) runCatching { Startup.open(this, entry) }.onFailure { Log.w("BarqApps", "${entry.id}: $it") }
    }

    /** After an update of the system: what it brought for Windows and Mac programs, before the first of them opens. */
    private suspend fun bringUpToDate() {
        withContext(Dispatchers.IO) { Setup.look(this@StartupService) }
        for (part in listOf(Part.WINDOWS, Part.MAC)) {
            if (Setup.states.value[part] != State.Old) continue
            SetupService.start(this, part, isQuiet = true)
            val state = Setup.states.map { it.getValue(part) }
            withTimeoutOrNull(BEGIN_MS) { state.first { it is State.Working } } ?: continue
            withTimeoutOrNull(UPDATE_MS) { state.first { it !is State.Working } }
        }
    }

    override fun onDestroy() = scope.cancel()

    private companion object {
        const val DESKTOP_MS = 4_000L
        const val BEGIN_MS = 10_000L
        const val UPDATE_MS = 15 * 60_000L
    }
}
