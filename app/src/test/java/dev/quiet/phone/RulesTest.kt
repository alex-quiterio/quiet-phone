package dev.quiet.phone

import dev.quiet.phone.domain.App
import dev.quiet.phone.domain.AppId
import dev.quiet.phone.domain.AppSearch
import dev.quiet.phone.domain.Incoming
import dev.quiet.phone.domain.Mode
import dev.quiet.phone.domain.Moment
import dev.quiet.phone.domain.NightSchedule
import dev.quiet.phone.domain.Rules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    private val phone = App(AppId("com.phone/.Dial"), "Phone")
    private val clock = App(AppId("com.clock/.Alarms"), "Clock")
    private val maps = App(AppId("com.maps/.Map"), "Maps")
    private val feed = App(AppId("com.feed/.Main"), "Feed")
    private val all = listOf(phone, clock, maps, feed)

    private val noon = Moment(millis = 1_000, hour = 12)
    private val lateEvening = Moment(millis = 1_000, hour = 23)

    private fun rules(
        quietMode: Boolean = true,
        night: NightSchedule? = null,
        blockedUntil: Map<AppId, Long> = emptyMap()
    ) = Rules(
        quietMode = quietMode,
        basic = setOf(phone.id, clock.id, maps.id),
        night = night,
        nightPackages = setOf("com.phone", "com.clock"),
        blockedUntil = blockedUntil
    )

    private fun from(app: App, ongoing: Boolean = false, callOrAlarm: Boolean = false, launchable: Boolean = true) =
        Incoming(app.id.packageName, fromQuiet = false, ongoing = ongoing, callOrAlarm = callOrAlarm, launchable)

    @Test
    fun `night schedule runs past midnight`() {
        val night = NightSchedule(startHour = 22, endHour = 7)
        assertTrue(night.covers(23))
        assertTrue(night.covers(3))
        assertFalse(night.covers(7))
        assertFalse(night.covers(12))
    }

    @Test
    fun `night schedule within one day`() {
        val nap = NightSchedule(startHour = 13, endHour = 15)
        assertTrue(nap.covers(14))
        assertFalse(nap.covers(15))
    }

    @Test
    fun `night wins over quiet`() {
        val night = NightSchedule(22, 7)
        assertEquals(Mode.NIGHT, rules(night = night).mode(lateEvening))
        assertEquals(Mode.QUIET, rules(night = night).mode(noon))
        assertEquals(Mode.OPEN, rules(quietMode = false).mode(noon))
    }

    @Test
    fun `quiet mode shows only the basic apps`() {
        assertEquals(listOf(phone, clock, maps), rules().available(all, noon))
        assertEquals(all, rules(quietMode = false).available(all, noon))
    }

    @Test
    fun `night shows only the phone and the clock`() {
        assertEquals(listOf(phone, clock), rules(night = NightSchedule(22, 7)).available(all, lateEvening))
    }

    @Test
    fun `a blocked app is hidden until its block ends`() {
        val blocked = rules(quietMode = false, blockedUntil = mapOf(feed.id to 5_000))
        assertFalse(feed in blocked.available(all, noon))
        assertTrue(feed in blocked.available(all, Moment(millis = 5_000, hour = 12)))
    }

    @Test
    fun `quiet mode silences apps outside the basic set`() {
        assertTrue(rules().silences(from(feed), noon))
        assertFalse(rules().silences(from(maps), noon))
        assertFalse(rules(quietMode = false).silences(from(feed), noon))
    }

    @Test
    fun `calls, alarms and ongoing notifications are never silenced`() {
        assertFalse(rules().silences(from(feed, callOrAlarm = true), noon))
        assertFalse(rules().silences(from(feed, ongoing = true), noon))
    }

    @Test
    fun `system packages without an icon are left alone`() {
        assertFalse(rules().silences(from(feed, launchable = false), noon))
    }

    @Test
    fun `a blocked app is silenced even with quiet mode off`() {
        val blocked = rules(quietMode = false, blockedUntil = mapOf(maps.id to 5_000))
        assertTrue(blocked.silences(from(maps), noon))
    }

    @Test
    fun `search puts names that start with the query first`() {
        val found = AppSearch.find(all, "c")
        assertEquals(listOf(clock), found)
        assertEquals(listOf(maps), AppSearch.find(all, " MA "))
        assertEquals(listOf(phone, clock), AppSearch.find(all, "o").sortedBy { all.indexOf(it) })
    }

    @Test
    fun `something is silenced in quiet mode, at night and during a block`() {
        assertTrue(rules().silencesSome(noon))
        assertTrue(rules(quietMode = false, night = NightSchedule(22, 7)).silencesSome(lateEvening))
        assertTrue(rules(quietMode = false, blockedUntil = mapOf(feed.id to 2_000L)).silencesSome(noon))
    }

    @Test
    fun `nothing is silenced with quiet mode off and no block running`() {
        assertFalse(rules(quietMode = false).silencesSome(noon))
        assertFalse(rules(quietMode = false, blockedUntil = mapOf(feed.id to 500L)).silencesSome(noon))
    }
}
