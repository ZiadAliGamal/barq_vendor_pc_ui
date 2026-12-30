package org.barqos.apps

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.barqos.apps.ui.failureText
import org.barqos.apps.ui.percentText
import org.barqos.apps.ui.stepText

/** Goes on with a setup when its window is closed, and shows in a notification how far it is. */
class SetupService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    /** Those that run or wait for their turn. */
    private val asked = mutableSetOf<Part>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RESTART) AddOn.restart(this)
        if (intent?.action == ACTION_BROWSER) return bringBrowser(intent.getBooleanExtra(EXTRA_QUIET, false))
        val part = intent?.getStringExtra(EXTRA_PART)?.let(Part::valueOf) ?: return START_NOT_STICKY.also { if (job?.isActive != true) stopSelf() }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.channel), NotificationManager.IMPORTANCE_LOW))
        startForeground(PROGRESS, notificationOf(State.Working("prepare", 0f), part), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (!asked.add(part)) return START_NOT_STICKY
        // One after the other: the start of the computer asks for the second when the first says that it is through, a moment before its end.
        val before = job
        job = scope.launch {
            before?.join()
            val shown = launch {
                // Once for every percent, and no more often than the system likes.
                Setup.states.map { it.getValue(part) }.filterIsInstance<State.Working>().distinctUntilChangedBy { it.step to (it.done * 100).toInt() }
                    .collect { state ->
                        manager.notify(PROGRESS, notificationOf(state, part))
                        delay(NOTIFY_MS)
                    }
            }
            Setup.turnOn(this@SetupService, part)
            shown.cancel()
            asked -= part
            if (asked.isEmpty() && !isBrowserAsked) stopForeground(STOP_FOREGROUND_REMOVE)
            // Stopped by the person: they know. And nobody asked for what the start of the computer brings up to date.
            Setup.states.value.getValue(part).takeIf { it is State.On || it is State.Failed || it is State.Restart }
                ?.takeIf { !intent.getBooleanExtra(EXTRA_QUIET, false) }?.let { manager.notify(RESULT, notificationOf(it, part)) }
            if (asked.isEmpty() && !isBrowserAsked) stopSelf()
        }
        return START_NOT_STICKY
    }

    private var isBrowserAsked = false

    /** The browser of the system, with Ubuntu when that is not there yet (Browser.kt). Waits for its turn like the others. */
    private fun bringBrowser(isQuiet: Boolean): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.channel), NotificationManager.IMPORTANCE_LOW))
        startForeground(PROGRESS, notificationOf(State.Working("prepare", 0f), Browser.NAME), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (isBrowserAsked) return START_NOT_STICKY
        isBrowserAsked = true
        val before = job
        job = scope.launch {
            before?.join()
            val shown = launch {
                Browser.state.filterIsInstance<State.Working>().distinctUntilChangedBy { it.step to (it.done * 100).toInt() }.collect { state ->
                    manager.notify(PROGRESS, notificationOf(state, Browser.NAME))
                    delay(NOTIFY_MS)
                }
            }
            Browser.bring(this@SetupService)
            shown.cancel()
            isBrowserAsked = false
            if (asked.isEmpty()) stopForeground(STOP_FOREGROUND_REMOVE)
            // One that nobody asked for tries again at the next start, and says nothing when that fails.
            Browser.state.value.takeIf { it is State.On || it is State.Failed && !isQuiet }?.let { manager.notify(RESULT, notificationOf(it, Browser.NAME)) }
            if (asked.isEmpty()) stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() = scope.cancel()

    private fun notificationOf(state: State, part: Part) = notificationOf(state, getString(titleOf(part)))

    private fun notificationOf(state: State, title: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_apps).setContentTitle(title).setContentIntent(open)
        when (state) {
            is State.Working -> notification.setOngoing(true).setOnlyAlertOnce(true).setContentText("${percentText(state.done)} · ${stepText(state.step)}")
                .setProgress(100, (state.done * 100).toInt(), false)
            is State.Failed -> notification.setAutoCancel(true).setContentText(failureText(state.reason))
            is State.Restart -> notification.setAutoCancel(true).addAction(restartAction())
                .setContentText(getString(if (state.isOn) R.string.google_restart_on else R.string.google_restart_off))
            else -> notification.setAutoCancel(true).setContentText(getString(R.string.ready))
        }
        return notification.build()
    }

    private fun restartAction(): Notification.Action {
        val restart = PendingIntent.getService(this, 1, Intent(this, SetupService::class.java).setAction(ACTION_RESTART), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(null, getString(R.string.restart), restart).build()
    }

    companion object {
        private const val ACTION_RESTART = "restart"
        private const val ACTION_BROWSER = "browser"
        private const val EXTRA_PART = "part"
        private const val EXTRA_QUIET = "quiet"
        private const val CHANNEL = "setup"
        private const val PROGRESS = 1
        private const val RESULT = 2
        private const val NOTIFY_MS = 700L

        /** [isQuiet]: without a word about how it ended. */
        fun start(context: Context, part: Part, isQuiet: Boolean = false) {
            context.startForegroundService(Intent(context, SetupService::class.java).putExtra(EXTRA_PART, part.name).putExtra(EXTRA_QUIET, isQuiet))
        }

        fun startBrowser(context: Context, isQuiet: Boolean = false) {
            context.startForegroundService(Intent(context, SetupService::class.java).setAction(ACTION_BROWSER).putExtra(EXTRA_QUIET, isQuiet))
        }

        fun titleOf(part: Part) = when (part) {
            Part.GOOGLE -> R.string.google_title
            Part.ARM -> R.string.arm_title
            Part.UBUNTU -> R.string.ubuntu_title
            Part.WINDOWS -> R.string.windows_title
            Part.MAC -> R.string.mac_title
        }
    }
}
