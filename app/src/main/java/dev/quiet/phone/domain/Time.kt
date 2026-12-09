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
