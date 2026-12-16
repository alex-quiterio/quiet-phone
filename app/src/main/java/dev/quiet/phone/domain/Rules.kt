package dev.quiet.phone.domain
import java.util.Calendar

/** What the phone is doing right now. Night wins over quiet. */
enum class Mode { NIGHT, QUIET, OPEN }

/** A notification as the rules see it. */
data class Incoming(
    val packageName: String,
    val fromQuiet: Boolean,
    val ongoing: Boolean,
    val callOrAlarm: Boolean,
    val launchable: Boolean
)

/**
 * The user's rules at one moment, and every decision that follows from
 * them: which apps can be opened and which notifications are dismissed.
 */
data class Rules(
    val quietMode: Boolean,
    val basic: Set<AppId>,
    val night: NightSchedule?,
    val nightPackages: Set<String>,
    val quietSchedule: QuietSchedule?,
    val blockedUntil: Map<AppId, Long>
) {
    fun mode(at: Moment): Mode = when {
        night?.covers(at.hour) == true -> Mode.NIGHT
        quietSchedule?.covers(at.hour, dayOfWeek(at)) == true -> Mode.QUIET
        quietMode -> Mode.QUIET
        else -> Mode.OPEN
    }

    /** Convert a Moment's millis to a day-of-week (1=Sunday … 7=Saturday). */
    private fun Moment.dayOfWeek(): Int {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = this.millis
        return calendar.get(Calendar.DAY_OF_WEEK) // 1 = Sunday, 7 = Saturday
    }

    /** True while any app's notifications are dismissed: in quiet or night mode, or during a block. */
    fun silencesSome(at: Moment): Boolean = mode(at) != Mode.OPEN || blocks(at).isNotEmpty()

    /** The blocks that have not run out yet. */
    fun blocks(at: Moment): Map<AppId, Long> = blockedUntil.filterValues { it > at.millis }

    fun isBlocked(packageName: String, at: Moment): Boolean = blocks(at).keys.any { it.packageName == packageName }

    /** The apps that can be opened: never a blocked one, and fewer in quiet and night mode. */
    fun available(apps: List<App>, at: Moment): List<App> {
        val blocked = blocks(at).keys
        val open = apps.filter { it.id !in blocked }
        return when (mode(at)) {
            Mode.NIGHT -> open.filter { it.id.packageName in nightPackages }
            Mode.QUIET -> open.filter { it.id in basic }
            Mode.OPEN -> open
        }
    }

    /**
     * True when the notification should be dismissed. Never Quiet's own,
     * never a call, an alarm or an ongoing one, and never a system package
     * that has no icon in the app list.
     */
    fun silences(incoming: Incoming, at: Moment): Boolean {
        if (incoming.fromQuiet || incoming.ongoing || incoming.callOrAlarm) {
            return false
        }
        if (isBlocked(incoming.packageName, at)) {
            return true
        }
        val allowed = when (mode(at)) {
            Mode.NIGHT -> nightPackages
            Mode.QUIET -> basic.map { it.packageName }.toSet()
            Mode.OPEN -> return false
        }
        return incoming.packageName !in allowed && incoming.launchable
    }
}
