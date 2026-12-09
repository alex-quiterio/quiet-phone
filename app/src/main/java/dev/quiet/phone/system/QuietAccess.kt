package dev.quiet.phone.system

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import dev.quiet.phone.application.Verdict
import dev.quiet.phone.quiet

/**
 * The accessibility service. It reads nothing from the screen. It tells
 * the allowance tracker which app is in front and when the phone is
 * unlocked, carries out the tracker's verdicts, and locks the phone when
 * the home screen asks.
 */
class QuietAccess : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val checkIn = Runnable { carryOut(quiet.tracker.checkIn()) }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> carryOut(quiet.tracker.screenWentOff())
                Intent.ACTION_USER_PRESENT -> carryOut(quiet.tracker.phoneWasUnlocked())
            }
        }
    }

    override fun onServiceConnected() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screen, filter)
        }
        instance = this
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacks(checkIn)
        try {
            unregisterReceiver(screen)
        } catch (e: IllegalArgumentException) {
            // Never connected, so never registered.
        }
        super.onDestroy()
    }

    override fun onInterrupt() {
        // Nothing is spoken or shown, so there is nothing to interrupt.
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val packageName = event.packageName?.toString()
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || packageName == null) {
            return
        }
        // Keyboards, the notification shade and other system windows are not
        // a change of app: only Quiet and packages with an icon count.
        if (packageName == this.packageName || quiet.installed.isLaunchable(packageName)) {
            carryOut(quiet.tracker.appCameToFront(packageName))
        }
    }

    /** Turns the screen off. False on Android 8, which cannot do it this way. */
    fun lock(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)

    private fun carryOut(verdict: Verdict) {
        if (verdict == Verdict.Unchanged) {
            return
        }
        handler.removeCallbacks(checkIn)
        when (verdict) {
            is Verdict.CheckIn -> handler.postDelayed(checkIn, verdict.millis)
            Verdict.SendHome -> performGlobalAction(GLOBAL_ACTION_HOME)
            else -> Unit
        }
    }

    companion object {
        /** The running service, or null while the user has not switched it on. */
        @Volatile
        var instance: QuietAccess? = null
            private set
    }
}
