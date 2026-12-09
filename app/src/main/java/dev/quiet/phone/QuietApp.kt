package dev.quiet.phone

import android.app.Application
import android.content.Context
import android.os.SystemClock
import dev.quiet.phone.application.AllowanceTracker
import dev.quiet.phone.application.Launcher
import dev.quiet.phone.application.Notebook
import dev.quiet.phone.application.NotificationFilter
import dev.quiet.phone.data.DeviceClock
import dev.quiet.phone.data.InstalledApps
import dev.quiet.phone.data.PrefsStore

/**
 * Where the layers are wired together: the storage and the clock (data)
 * are handed to the use cases (application), which the screens (ui) and
 * the Android services (system) then use.
 */
class QuietApp : Application() {
    private val clock by lazy { DeviceClock() }
    private val store by lazy { PrefsStore(this, clock) }

    val installed by lazy { InstalledApps(this, store) }
    val launcher by lazy { Launcher(store, store, store, clock) }
    val notebook by lazy { Notebook(store) }
    val notifications by lazy { NotificationFilter(store, store, clock) }
    val tracker by lazy { AllowanceTracker(store, store, clock) { SystemClock.elapsedRealtime() } }
}

val Context.quiet: QuietApp get() = applicationContext as QuietApp
