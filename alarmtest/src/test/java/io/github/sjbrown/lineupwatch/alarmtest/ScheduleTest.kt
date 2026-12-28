package io.github.sjbrown.lineupwatch.alarmtest

import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleTest {
    private fun at(time: String) = ZonedDateTime.parse("2027-01-09T$time-07:00[America/Edmonton]")

    @Test
    fun `an hour has the ten default minutes`() {
        val minutes = Schedule.between(at("08:01:00"), at("09:01:00")).map { it.minute }
        assertEquals(listOf(29, 30, 54, 55, 56, 57, 58, 59, 0, 1), minutes)
    }

    @Test
    fun `next is always later, on the exact minute`() {
        assertEquals(at("09:55:00"), Schedule.nextAfter(at("09:54:00")))
        assertEquals(at("09:55:00"), Schedule.nextAfter(at("09:54:59.999")))
        assertEquals(at("10:29:00"), Schedule.nextAfter(at("10:01:00")))
    }

    @Test
    fun `runs past midnight`() {
        assertEquals(at("00:00:00").plusDays(1), Schedule.nextAfter(at("23:59:10")))
    }

    @Test
    fun `an alarm on time skips nothing`() {
        assertTrue(Schedule.between(at("09:54:00"), at("09:54:03")).isEmpty())
    }

    @Test
    fun `an alarm nine minutes late skips the ones in between`() {
        assertEquals(7, Schedule.between(at("09:54:00"), at("10:03:00")).size)
    }

    @Test
    fun `keeps to the clock when daylight saving starts`() {
        val before = ZonedDateTime.parse("2027-03-14T01:59:00-07:00[America/Edmonton]")
        val next = Schedule.nextAfter(before)
        assertEquals(before.plusMinutes(1), next)
        assertEquals(3, next.hour)
    }
}
