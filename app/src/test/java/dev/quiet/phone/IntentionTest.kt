package dev.quiet.phone

import dev.quiet.phone.domain.Intention
import dev.quiet.phone.domain.Moment
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentionTest {
    private val midnight = 10_000L
    private val intention = Intention("finish the report", until = midnight)

    private val sameDay = Moment(millis = midnight - 1, hour = 23)
    private val nextDay = Moment(millis = midnight, hour = 0)

    @Test
    fun `shown until midnight`() {
        assertTrue(intention.shows(sameDay, stays = false))
    }

    @Test
    fun `gone at midnight`() {
        assertFalse(intention.shows(nextDay, stays = false))
    }

    @Test
    fun `kept past midnight when it stays`() {
        assertTrue(intention.shows(nextDay, stays = true))
    }
}
