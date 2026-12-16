package dev.quiet.phone.domain

/** One point in time: the instant, and the hour of the day it falls in. */
data class Moment(val millis: Long, val hour: Int)

/** Where the domain gets the time from, so tests can set it. */
interface Clock {
    fun now(): Moment

    /** The instant today ends. */
    fun nextMidnight(): Long
}

/** The hours night mode covers. It may run past midnight, such as 22 to 7. */
data class NightSchedule(val startHour: Int, val endHour: Int) {
    fun covers(hour: Int): Boolean {
        if (startHour <= endHour) {
            return hour in startHour until endHour
        }
        return hour >= startHour || hour < endHour
    }
}

/** The hours quiet mode covers, optionally restricted to specific days of the week. */
data class QuietSchedule(
    val startHour: Int,
    val endHour: Int,
    val daysOfWeek: Int = 0x7F /* bitmask: 1=Sunday, 2=Monday, …, 64=Saturday */
) {
    /** Bit mask where bit d (1 << d) represents day d (Sunday=0..Saturday=6). */
    private val dayMask: Int = daysOfWeek

    /**
     * Returns true if the given hour falls within the schedule's range
     * and the given day-of-week (0=Sunday … 6=Saturday) is included.
     */
    fun covers(hour: Int, dayOfWeek: Int): Boolean {
        // Check if this day is included in the mask (Sunday=1, Monday=2, …, Saturday=64)
        val dayBit = 1 << dayOfWeek
        if ((dayMask and dayBit) == 0) {
            return false
        }
        // Now check hour range (same logic as NightSchedule)
        if (startHour <= endHour) {
            return hour in startHour until endHour
        }
        return hour >= startHour || hour < endHour
    }
}
