package com.minseo.piyakbank.platform

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.minseo.piyakbank.MainActivity
import com.minseo.piyakbank.R
import com.minseo.piyakbank.core.WatchAction
import com.minseo.piyakbank.core.WorkActions
import com.minseo.piyakbank.core.WorkProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** System boundary of the ongoing work notification: tests can refuse permission or delivery. */
internal interface ProgressSystem {
    /** The app-wide permission and this notification's own channel are both on. */
    fun available(): Boolean
    /** What is on screen now. A notification the system dropped (reboot, timeout) is not posted. */
    fun posted(): WorkProgress.Posted?
    /** The shift whose notification the user swiped away. */
    fun dismissed(): String?
    fun show(live: WorkProgress.Live)
    fun result(finished: WorkProgress.Finished)
    fun clear()
}

/**
 * The work in progress as an ongoing notification, Android's counterpart of the lock screen
 * Live Activity: paid time as a running clock, the wage, and buttons to rest and to finish.
 * It only shows what was saved; `WorkProgress.plan` decides when to post, leave or remove it.
 */
object WorkProgressNotifier {
    private const val CHANNEL = "work_progress"
    private const val ID = 8
    private const val STORE = "work_progress"

    fun available(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        channel(manager)
        return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun synchronize(context: Context, state: PersistentState, nowMillis: Long) = synchronize(state, nowMillis, AndroidProgressSystem(context))

    internal fun synchronize(state: PersistentState, nowMillis: Long, system: ProgressSystem) {
        // Asked again on every change: the permission and the channel can be turned off at any time,
        // so the saved setting alone never counts as "shown".
        val enabled = state.settings.progressNotification && system.available()
        val plan = WorkProgress.plan(enabled, state.settings.onboarded, state.data, state.instanceId, state.settings.wage,
            system.posted(), system.dismissed(), nowMillis)
        try {
            when (plan) {
                WorkProgress.Plan.Clear -> system.clear()
                WorkProgress.Plan.Leave -> Unit
                is WorkProgress.Plan.Show -> system.show(plan.live)
                is WorkProgress.Plan.Result -> system.result(plan.finished)
            }
        } catch (_: SecurityException) {
            // The permission went away between the check and the post. Nothing about the bank changes.
            system.clear()
        }
    }

    /** The user swiped the notification of this shift away: it stays away until the next shift. */
    internal fun dismissed(context: Context, session: String?) {
        if (session.isNullOrEmpty()) return
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().clear().putString("dismissed", session).apply()
    }

    private fun channel(manager: NotificationManager) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "근무 진행 표시", NotificationManager.IMPORTANCE_LOW).apply {
            description = "근무하는 동안 휴식을 뺀 근무 시간과 쉬기·마치기 버튼을 보여 드려요."
            setShowBadge(false)
        })
    }

    private class AndroidProgressSystem(private val context: Context) : ProgressSystem {
        private val manager = context.getSystemService(NotificationManager::class.java)
        private val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)

        override fun available() = WorkProgressNotifier.available(context)

        override fun posted(): WorkProgress.Posted? = try {
            val session = prefs.getString("session", null)
            if (session == null || manager.activeNotifications.none { it.id == ID }) null
            else WorkProgress.Posted(session, prefs.getString("stage", null).orEmpty(), prefs.getBoolean("finished", false),
                if (prefs.contains("timer")) prefs.getLong("timer", 0) else null)
        } catch (_: ClassCastException) { null }

        override fun dismissed(): String? = try { prefs.getString("dismissed", null) } catch (_: ClassCastException) { null }

        override fun show(live: WorkProgress.Live) {
            requirePermission()
            channel(manager)
            fun button(action: WatchAction): Notification.Action {
                val builder = Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_notification),
                    WorkActions.label(action), WorkActionReceiver.pending(context, "notification", action, live.shown))
                // Finishing saves the shift and credits points: never from a locked screen by accident.
                if (action == WatchAction.FINISH && Build.VERSION.SDK_INT >= 31) builder.setAuthenticationRequired(true)
                return builder.build()
            }
            fun clock(builder: Notification.Builder) = builder.setShowWhen(!live.paused).setWhen(live.timerStartMillis).setUsesChronometer(!live.paused)
            // Where the system hides notification content, the wage and the money stay out.
            val covered = clock(base(live.title)).setContentText(if (live.paused) live.paidText else "휴식 제외 근무 시간").build()
            val dismissed = PendingIntent.getBroadcast(context, 0,
                Intent(context, WorkActionReceiver::class.java).setAction(WorkActionReceiver.DISMISSED).putExtra(WorkActionReceiver.EXTRA_SESSION, live.sessionId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val builder = clock(base(live.title)).setContentText(live.detail).setSubText(if (live.paused) live.paidText else null)
                .setOngoing(true).setCategory(Notification.CATEGORY_PROGRESS).setPublicVersion(covered).setDeleteIntent(dismissed)
            live.actions.forEach { builder.addAction(button(it)) }
            manager.notify(ID, builder.build())
            prefs.edit().clear().putString("session", live.sessionId).putString("stage", live.shown.stage).putBoolean("finished", false)
                .putLong("timer", live.timerStartMillis).apply()
        }

        override fun result(finished: WorkProgress.Finished) {
            requirePermission()
            channel(manager)
            val builder = base(finished.title).setContentText(finished.detail).setShowWhen(false).setAutoCancel(true)
                .setTimeoutAfter(WorkProgress.finishedLingerMillis).setPublicVersion(base(finished.title).setShowWhen(false).build())
            manager.notify(ID, builder.build())
            prefs.edit().putBoolean("finished", true).apply()
        }

        override fun clear() {
            manager.cancel(ID)
            if (prefs.all.isNotEmpty()) prefs.edit().clear().apply()
        }

        private fun base(title: String): Notification.Builder {
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            return Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle(title)
                .setContentIntent(open).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
        }

        private fun requirePermission() {
            if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) throw SecurityException("알림 권한이 해제됐어요.")
        }
    }
}

/** A work button outside the app's own screens: the ongoing notification, the widget, the quick settings tile. */
class WorkActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? PiyakApplication ?: return
        if (intent.action == DISMISSED) { WorkProgressNotifier.dismissed(app, intent.getStringExtra(EXTRA_SESSION)); return }
        val action = WatchAction.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_ACTION) } ?: return
        // The work this button was drawn for. If the saved work has moved on, nothing is changed.
        val shown = WorkActions.Shown(intent.getStringExtra(EXTRA_SESSION).orEmpty(), intent.getStringExtra(EXTRA_STAGE).orEmpty())
        val pending = goAsync()
        app.repository.scope.launch {
            try { OutsideWork.run(app, action, shown) } finally { pending.finish() }
        }
    }

    companion object {
        internal const val DISMISSED = "com.minseo.piyakbank.work.DISMISSED"
        internal const val EXTRA_ACTION = "action"
        internal const val EXTRA_SESSION = "session"
        internal const val EXTRA_STAGE = "stage"

        /** One pending intent per place and action; drawing the place again refreshes the work it carries. */
        internal fun pending(context: Context, source: String, action: WatchAction, shown: WorkActions.Shown): PendingIntent {
            val intent = Intent(context, WorkActionReceiver::class.java).setAction("com.minseo.piyakbank.work.$source.${action.name}")
                .putExtra(EXTRA_ACTION, action.name).putExtra(EXTRA_SESSION, shown.session).putExtra(EXTRA_STAGE, shown.stage)
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}

internal object OutsideWork {
    /**
     * Runs one action through the repository's commit and says what happened. Finishing is refused
     * on a locked device whatever the caller did, and a refusal redraws every place from what is saved.
     */
    suspend fun run(app: PiyakApplication, action: WatchAction, shown: WorkActions.Shown) {
        val message = try {
            if (action == WatchAction.FINISH && app.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true) WorkActions.locked
            else app.repository.external(action, shown)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            try { app.repository.refresh() } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
            PiyakRepository.describe(error)
        }
        Handler(Looper.getMainLooper()).post { Toast.makeText(app, message, Toast.LENGTH_LONG).show() }
    }
}
