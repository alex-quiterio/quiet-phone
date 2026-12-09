package dev.quiet.phone

import dev.quiet.phone.application.AllowanceTracker
import dev.quiet.phone.application.Verdict
import dev.quiet.phone.domain.Allowance
import dev.quiet.phone.domain.AppId
import dev.quiet.phone.domain.Clock
import dev.quiet.phone.domain.Moment
import dev.quiet.phone.domain.NightSchedule
import dev.quiet.phone.domain.Rules
import dev.quiet.phone.domain.RulesRepository
import dev.quiet.phone.domain.UsageRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class AllowanceTrackerTest {
    private val feed = AppId("com.feed/.Main")
    private val minute = 60_000L
    private var uptime = 0L

    private val clock = object : Clock {
        override fun now() = Moment(millis = 1_000, hour = 12)

        override fun nextMidnight() = MIDNIGHT
    }

    private val rules = object : RulesRepository {
        val blocked = mutableMapOf<AppId, Long>()
        override var quietMode = false
        override var basic: Set<AppId>? = emptySet()
        override var night: NightSchedule? = null
        override var nightPackages: Set<String>? = emptySet()

        override fun block(app: AppId, until: Long) {
            blocked[app] = until
        }

        override fun rules() = Rules(quietMode, basic.orEmpty(), night, nightPackages.orEmpty(), blocked)

        override fun onRulesChanged(listener: () -> Unit): () -> Unit = {}
    }

    private val usage = object : UsageRepository {
        val allowances = mutableMapOf<AppId, Allowance>()
        val used = mutableMapOf<String, Long>()
        override var unlocksToday = 0

        override fun countUnlock() {
            unlocksToday++
        }

        override fun allowanceOf(app: AppId) = allowances[app]

        override fun setAllowance(app: AppId, allowance: Allowance?) {
            if (allowance == null) {
                allowances.remove(app)
            } else {
                allowances[app] = allowance
            }
        }

        override fun appsWithAllowance(packageName: String) = allowances.keys.filter { it.packageName == packageName }

        override fun usedToday(packageName: String) = used[packageName] ?: 0

        override fun addUsage(packageName: String, millis: Long) {
            used[packageName] = usedToday(packageName) + millis
        }
    }

    private val tracker = AllowanceTracker(usage, rules, clock) { uptime }

    @Test
    fun `an app without an allowance may stay`() {
        assertEquals(Verdict.Stay, tracker.appCameToFront("com.maps"))
    }

    @Test
    fun `an app with an allowance is checked when the allowance would run out`() {
        usage.setAllowance(feed, Allowance(minutesPerDay = 5))
        assertEquals(Verdict.CheckIn(5 * minute), tracker.appCameToFront("com.feed"))
        assertEquals(Verdict.Unchanged, tracker.appCameToFront("com.feed"))
    }

    @Test
    fun `time is counted only while the app is in front`() {
        usage.setAllowance(feed, Allowance(minutesPerDay = 5))
        tracker.appCameToFront("com.feed")
        uptime += 2 * minute
        tracker.appCameToFront("com.maps")
        uptime += 10 * minute
        assertEquals(Verdict.CheckIn(3 * minute), tracker.appCameToFront("com.feed"))
    }

    @Test
    fun `a used up allowance blocks the app until midnight and sends it home`() {
        usage.setAllowance(feed, Allowance(minutesPerDay = 5))
        tracker.appCameToFront("com.feed")
        uptime += 5 * minute
        assertEquals(Verdict.SendHome, tracker.checkIn())
        assertEquals(MIDNIGHT, rules.blocked[feed])
        tracker.appCameToFront("com.quiet")
        assertEquals(Verdict.SendHome, tracker.appCameToFront("com.feed"))
    }

    @Test
    fun `the screen being off does not count, and unlocking resumes the same app`() {
        usage.setAllowance(feed, Allowance(minutesPerDay = 5))
        tracker.appCameToFront("com.feed")
        uptime += minute
        tracker.screenWentOff()
        uptime += 60 * minute
        assertEquals(Verdict.CheckIn(4 * minute), tracker.phoneWasUnlocked())
        assertEquals(1, usage.unlocksToday)
    }

    private companion object {
        const val MIDNIGHT = 99_000L
    }
}
