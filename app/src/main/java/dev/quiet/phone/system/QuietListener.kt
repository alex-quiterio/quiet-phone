package dev.quiet.phone.system

import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.quiet.phone.domain.Incoming
import dev.quiet.phone.quiet

/**
 * Hands each notification to the notification filter and dismisses the
 * ones it silences. Runs only after the user gives Quiet notification
 * access in the phone's settings.
 *
 * Android makes a notification's sound before Quiet can dismiss it. So
 * while anything is silenced, Quiet asks Android to keep every
 * notification silent, and plays the sound of the ones that stay itself.
 */
class QuietListener : NotificationListenerService() {
    private var stopWatching: (() -> Unit)? = null
    private var hints = 0
    private var ticking = false
    private val alerted = mutableSetOf<String>()
    private val effects by lazy { Effects(this) }

    /** Night mode and blocks begin and end by the clock, not by a change of the rules. */
    private val minute = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = mute()
    }

    override fun onCreate() {
        super.onCreate()
        stopWatching = quiet.notifications.onRulesChanged {
            mute()
            sweep()
        }
    }

    override fun onDestroy() {
        stopWatching?.invoke()
        super.onDestroy()
    }

    override fun onListenerConnected() {
        hints = 0
        mute()
        val filter = IntentFilter(Intent.ACTION_TIME_TICK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(minute, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(minute, filter)
        }
        ticking = true
        sweep()
    }

    override fun onListenerDisconnected() {
        if (ticking) {
            unregisterReceiver(minute)
            ticking = false
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val wasMuted = hints != 0
        mute()
        val first = alerted.add(sbn.key)
        if (!consider(sbn) && wasMuted) {
            ring(sbn, first)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        alerted -= sbn.key
    }

    /** Asks Android to keep notifications silent while some are silenced, and to stop when none are. */
    private fun mute() {
        val wanted = when {
            quiet.notifications.silencesSome() -> HINT_HOST_DISABLE_NOTIFICATION_EFFECTS
            else -> 0
        }
        if (wanted != hints) {
            try {
                requestListenerHints(wanted)
                hints = wanted
            } catch (e: RuntimeException) {
                // Not connected yet.
            }
        }
    }

    /** Goes over what is already showing, when the rules change. */
    private fun sweep() {
        val showing = try {
            activeNotifications
        } catch (e: RuntimeException) {
            null // Not connected yet.
        }
        showing?.forEach { consider(it) }
    }

    /** Dismisses the notification if the rules silence it. True when it did. */
    private fun consider(sbn: StatusBarNotification): Boolean {
        val category = sbn.notification.category
        val incoming = Incoming(
            packageName = sbn.packageName,
            fromQuiet = sbn.packageName == packageName,
            ongoing = sbn.isOngoing,
            callOrAlarm = category == Notification.CATEGORY_CALL || category == Notification.CATEGORY_ALARM,
            launchable = quiet.installed.isLaunchable(sbn.packageName)
        )
        val silenced = quiet.notifications.silences(incoming)
        if (silenced) {
            val title = sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            quiet.notifications.record(quiet.installed.labelOf(sbn.packageName), title)
            cancelNotification(sbn.key)
        }
        return silenced
    }

    /**
     * Plays the sound of a notification that stays, since Android was asked
     * not to. Only where Android itself would have: not for a quiet channel,
     * not against Do Not Disturb, not for an update that alerts only once,
     * and not for the half of a group that leaves the sound to the other.
     */
    private fun ring(sbn: StatusBarNotification, first: Boolean) {
        val ranking = Ranking()
        val known = try {
            currentRanking.getRanking(sbn.key, ranking)
        } catch (e: RuntimeException) {
            false // Not connected yet.
        }
        val notification = sbn.notification
        val again = !first && notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0
        val summary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val leftToOthers = when {
            !sbn.isGroup -> false
            notification.groupAlertBehavior == Notification.GROUP_ALERT_SUMMARY -> !summary
            notification.groupAlertBehavior == Notification.GROUP_ALERT_CHILDREN -> summary
            else -> false
        }
        val loud = known &&
            ranking.importance >= NotificationManager.IMPORTANCE_DEFAULT &&
            ranking.matchesInterruptionFilter()
        if (loud && !again && !leftToOthers) {
            effects.play(ranking.channel)
        }
    }
}
