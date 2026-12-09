package dev.quiet.phone.data

import dev.quiet.phone.domain.Clock
import dev.quiet.phone.domain.Moment
import java.util.Calendar

/** The phone's own clock. */
class DeviceClock : Clock {
    override fun now(): Moment {
        val calendar = Calendar.getInstance()
        return Moment(calendar.timeInMillis, calendar.get(Calendar.HOUR_OF_DAY))
    }

    override fun nextMidnight(): Long = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
