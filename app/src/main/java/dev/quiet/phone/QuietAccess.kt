package dev.quiet.phone

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

/**
 * The accessibility service. It is used for three things and reads nothing
 * from the screen:
 *
 * - locking the phone when the home screen is tapped twice,
 * - counting how many times the phone is unlocked each day,
 * - knowing which app is in front, to count time against a daily
 *   allowance and to send a blocked app back to the home screen.
 */
class QuietAccess : AccessibilityService() {
    private lateinit var store: Store
    private val handler = Handler(Looper.getMainLooper())

    /** The package in front, when it started being in front, and the one before the screen went off. */
    private var current: String? = null
    private var since = 0L
    private var beforeScreenOff: String? = null

    private val allowanceEnds = Runnable {
        flush()
        val pkg = current ?: return@Runnable
        val left = store.allowanceLeft(pkg) ?: return@Runnable
        if (left <= 0) usedUp(pkg) else schedule(left)
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    beforeScreenOff = current
                    switchTo(null)
                }
                Intent.ACTION_USER_PRESENT -> {
                    store.countUnlock()
                    // The same app is usually still in front after unlocking,
                    // and no window event says so.
                    if (current == null) switchTo(beforeScreenOff)
                }
            }
        }
    }

    override fun onServiceConnected() {
        store = Store(this)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screen, filter)
        }
        instance = this
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacks(allowanceEnds)
        try {
            unregisterReceiver(screen)
        } catch (e: Exception) {
            // Never connected, so never registered.
        }
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == current) return
        // Keyboards, the notification shade and other system windows are not
        // a change of app: only packages with an icon in the app list count.
        if (pkg != packageName && packageManager.getLaunchIntentForPackage(pkg) == null) return
        switchTo(pkg)
    }

    /** Turns the screen off. False on Android 8, which cannot do it this way. */
    fun lock(): Boolean =
        Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)

    private fun switchTo(pkg: String?) {
        flush()
        handler.removeCallbacks(allowanceEnds)
        current = pkg
        since = SystemClock.elapsedRealtime()
        if (pkg == null) return
        if (pkg in store.blockedPackages) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }
        val left = store.allowanceLeft(pkg) ?: return
        if (left <= 0) usedUp(pkg) else schedule(left)
    }

    /** Adds the time since the last count to the app in front. */
    private fun flush() {
        val pkg = current ?: return
        val now = SystemClock.elapsedRealtime()
        if (store.allowanceLeft(pkg) != null) store.addUsage(pkg, now - since)
        since = now
    }

    private fun schedule(left: Long) {
        handler.removeCallbacks(allowanceEnds)
        handler.postDelayed(allowanceEnds, left)
    }

    private fun usedUp(pkg: String) {
        store.blockUntilTomorrow(pkg)
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    companion object {
        /** The running service, or null while the user has not switched it on. */
        @Volatile
        var instance: QuietAccess? = null
            private set
    }
}
