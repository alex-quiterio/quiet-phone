package dev.quiet.phone

import android.app.Notification
import android.content.SharedPreferences
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Dismisses notifications from blocked apps, and, in quiet mode or at
 * night, from every app outside the allowed set. What it dismisses is kept
 * in a short list the user can read later. Runs only after the user gives
 * Quiet notification access in the phone's settings.
 *
 * Left alone on purpose: calls and alarms, ongoing notifications (music,
 * navigation, a running timer), and system packages that have no icon in
 * the app list.
 */
class QuietListener : NotificationListenerService() {
    private lateinit var store: Store

    // Held in a field: SharedPreferences keeps only a weak reference.
    private val onChange = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Store.KEY_QUIET || key == Store.KEY_BASIC || key == Store.KEY_BLOCKED) sweep()
    }

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        store.onChange(onChange)
    }

    override fun onListenerConnected() = sweep()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (unwanted(sbn, store.allowedPackages(), store.blockedPackages)) dismiss(sbn)
    }

    /** Clears what is already showing, when the rules change. */
    private fun sweep() {
        val allowed = store.allowedPackages()
        val blocked = store.blockedPackages
        if (allowed == null && blocked.isEmpty()) return
        val active = try {
            activeNotifications
        } catch (e: Exception) {
            null // Not connected yet.
        } ?: return
        for (sbn in active) if (unwanted(sbn, allowed, blocked)) dismiss(sbn)
    }

    private fun dismiss(sbn: StatusBarNotification) {
        val app = try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(sbn.packageName, 0)
            ).toString()
        } catch (e: Exception) {
            sbn.packageName
        }
        val title = sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)
        store.addFiltered(if (title.isNullOrBlank()) app else "$app — $title")
        cancelNotification(sbn.key)
    }

    /** [allowed] is null when nothing but blocked apps is being filtered. */
    private fun unwanted(
        sbn: StatusBarNotification, allowed: Set<String>?, blocked: Set<String>
    ): Boolean {
        val pkg = sbn.packageName
        if (pkg == packageName || sbn.isOngoing) return false
        val category = sbn.notification.category
        if (category == Notification.CATEGORY_CALL || category == Notification.CATEGORY_ALARM) {
            return false
        }
        if (pkg in blocked) return true
        if (allowed == null || pkg in allowed) return false
        // Only apps the user could open themselves; system services stay.
        return packageManager.getLaunchIntentForPackage(pkg) != null
    }
}
