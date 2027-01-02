package io.github.sjbrown.lineupwatch.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleTest {
    private val zone = ZoneId.of("America/Denver")
    private val day = LocalDate.of(2026, 12, 27) // A Sunday.
    private val schedule = Schedule()

    private fun at(time: String, on: LocalDate = day) = on.atTime(LocalTime.parse(time)).atZone(zone).toInstant()

    @Test
    fun `a default day runs from 7 00 to 4 01, 10 times an hour`() {
        val checks = schedule.checksOn(day, zone)
        assertEquals(listOf("07:00", "07:01", "07:29", "07:30", "07:54").map(::at), checks.take(5))
        assertEquals(listOf("15:58", "15:59", "16:00", "16:01").map(::at), checks.takeLast(4))
        assertEquals(9 * 10 + 2, checks.size)
    }

    @Test
    fun `finds the next check, overnight too`() {
        assertEquals(at("09:55"), schedule.nextAfter(at("09:54"), zone))
        assertEquals(at("07:00", day.plusDays(1)), schedule.nextAfter(at("16:01"), zone))
        assertEquals(at("07:00"), schedule.nextAfter(at("00:00"), zone))
    }

    @Test
    fun `skips days that aren't scheduled`() {
        val weekdays = schedule.copy(days = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
        assertEquals(at("07:00", day.plusDays(1)), weekdays.nextAfter(at("12:00"), zone))
        assertEquals(at("07:00", day.plusDays(3)), weekdays.firstCheckAfterDay(day.plusDays(1), zone))
        val oneDay = schedule.copy(days = setOf(DayOfWeek.SUNDAY))
        assertEquals(at("07:00", day.plusDays(7)), oneDay.nextAfter(at("16:01"), zone))
    }

    @Test
    fun `the stagger moves every check and keeps them a minute apart`() {
        val late = schedule.copy(staggerSeconds = 45)
        assertEquals(at("09:54").plusSeconds(45), late.nextAfter(at("09:54"), zone))
        assertEquals(at("09:55").plusSeconds(45), late.nextAfter(at("09:54").plusSeconds(45), zone))
    }

    @Test
    fun `a clock change doesn't skip or repeat a day`() {
        val before = ZonedDateTime.parse("2027-03-13T16:01:00-07:00[America/Denver]").toInstant()
        assertEquals(ZonedDateTime.parse("2027-03-14T07:00:00-06:00[America/Denver]").toInstant(), schedule.nextAfter(before, zone))
    }
}
