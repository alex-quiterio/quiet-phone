package dev.quiet.phone.system

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.quiet.phone.domain.Incoming
import dev.quiet.phone.quiet

/**
 * Hands each notification to the notification filter and dismisses the
 * ones it silences. Runs only after the user gives Quiet notification
 * access in the phone's settings.
 */
class QuietListener : NotificationListenerService() {
    private var stopWatching: (() -> Unit)? = null

    override fun onCreate() {
        super.onCreate()
        stopWatching = quiet.notifications.onRulesChanged { sweep() }
    }

    override fun onDestroy() {
        stopWatching?.invoke()
        super.onDestroy()
    }

    override fun onListenerConnected() = sweep()

    override fun onNotificationPosted(sbn: StatusBarNotification) = consider(sbn)

    /** Goes over what is already showing, when the rules change. */
    private fun sweep() {
        val showing = try {
            activeNotifications
        } catch (e: RuntimeException) {
            null // Not connected yet.
        }
        showing?.forEach { consider(it) }
    }

    private fun consider(sbn: StatusBarNotification) {
        val category = sbn.notification.category
        val incoming = Incoming(
            packageName = sbn.packageName,
            fromQuiet = sbn.packageName == packageName,
            ongoing = sbn.isOngoing,
            callOrAlarm = category == Notification.CATEGORY_CALL || category == Notification.CATEGORY_ALARM,
            launchable = quiet.installed.isLaunchable(sbn.packageName)
        )
        if (quiet.notifications.silences(incoming)) {
            val title = sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            quiet.notifications.record(quiet.installed.labelOf(sbn.packageName), title)
            cancelNotification(sbn.key)
        }
    }
}
