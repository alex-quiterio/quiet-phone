package dev.quiet.phone.ui

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import dev.quiet.phone.domain.AppId

/** Screens open with a plain fade instead of the system's zoom. */
fun Context.fade(): Bundle =
    ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()

/** Opens an app the way a home screen does. */
fun Context.open(app: AppId) {
    val intent = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(ComponentName.unflattenFromString(app.value))
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    start(intent)
}

/** Starts a screen, and does nothing if no app on the phone can show it. */
fun Context.start(intent: Intent) {
    try {
        startActivity(intent, fade())
    } catch (e: ActivityNotFoundException) {
        // Removed or disabled since the list was read, or nothing handles it.
    } catch (e: SecurityException) {
        // The app does not let others open this screen.
    }
}
