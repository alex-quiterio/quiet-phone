package dev.quiet.phone.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import dev.quiet.phone.domain.App
import dev.quiet.phone.domain.AppId
import dev.quiet.phone.domain.HomeRepository

/** What is installed on the phone, read from the package manager. */
class InstalledApps(private val context: Context, private val home: HomeRepository) {
    private val packages: PackageManager get() = context.packageManager

    /** Every app with an icon in a normal launcher, under the user's own name for it if they gave one. */
    fun all(): List<App> {
        val launchable = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packages.queryIntentActivities(launchable, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map {
                val id = AppId(ComponentName(it.activityInfo.packageName, it.activityInfo.name).flattenToString())
                App(id, home.nameOf(id) ?: it.loadLabel(packages).toString())
            }
            .sortedBy { it.label.lowercase() }
    }

    fun isLaunchable(packageName: String): Boolean = packages.getLaunchIntentForPackage(packageName) != null

    fun labelOf(packageName: String): String = try {
        packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        packageName
    }

    /** The phone's own apps for calls, texts, contacts, camera, clock, calendar, maps, sums and settings. */
    fun basicPackages(): Set<String> {
        val probes = listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CONTACTS),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent(AlarmClock.ACTION_SHOW_ALARMS),
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")),
            Intent(Settings.ACTION_SETTINGS)
        )
        val texts = try {
            Telephony.Sms.getDefaultSmsPackage(context)
        } catch (e: RuntimeException) {
            null // A phone without telephony.
        }
        return (probes.map { handlerOf(it) } + dialer() + texts).filterNotNull().toSet()
    }

    /** At night only the phone and the clock stay. */
    fun nightPackages(): Set<String> = setOfNotNull(dialer(), handlerOf(Intent(AlarmClock.ACTION_SHOW_ALARMS)))

    private fun dialer(): String? = try {
        (context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)?.defaultDialerPackage
    } catch (e: RuntimeException) {
        null // A phone without telephony.
    }

    private fun handlerOf(intent: Intent): String? =
        packages.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
}
