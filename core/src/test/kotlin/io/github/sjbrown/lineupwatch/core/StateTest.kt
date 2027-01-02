package io.github.sjbrown.lineupwatch.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StateTest {
    private val zone = ZoneId.of("America/Denver")
    private val sunday = LocalDate.of(2026, 12, 27)
    private val monday = sunday.plusDays(1)
    private val failed = Outcome.Failed("timed out")
    private val loginStopped = Outcome.LoginStopped("wrong username or password", wrongPassword = true)

    private fun at(time: String, day: LocalDate = sunday): Instant = day.atTime(LocalTime.parse(time)).atZone(zone).toInstant()

    private fun calendar(vararg shifts: String, day: LocalDate = sunday) =
        Outcome.Success(Calendar(day, shifts.map { Shift(it, at("10:00", day), at("11:00", day), it, null, null) }, emptyList()))

    private fun State.after(time: String, outcome: Outcome, day: LocalDate = sunday) = checked(outcome, at(time, day)).state
    private fun State.says(time: String, day: LocalDate = sunday) = notice(at(time, day), zone).run { "$title | $text" }

    /** Checked at 7:00 with nothing on the calendar. */
    private val quiet = State(ready = true).after("07:00", calendar())
    private val changed = quiet.after("09:56", calendar("a")).after("09:57", calendar("a"))

    @Test
    fun `says when nothing has changed`() {
        assertEquals("No new changes | Last checked 9:57", quiet.after("09:57", calendar()).says("09:57"))
        assertEquals("No new changes | Not checked yet", State(ready = true).says("07:00"))
    }

    @Test
    fun `a change stays until it is seen`() {
        assertEquals("Calendar changed, 9:56 | Last checked 9:57", changed.says("09:57"))
        val id = changed.unseenChange!!.id
        assertEquals("No new changes | Last checked 9:57", changed.swiped(id, at("09:58")).says("09:58"))
        assertEquals("No new changes | Last checked 9:57", changed.seen(id).says("09:58"))
    }

    @Test
    fun `only a real change alerts`() {
        assertTrue(quiet.checked(calendar("a"), at("09:56")).isChange)
        assertFalse(changed.checked(calendar("a"), at("09:58")).isChange)
        assertFalse(changed.checked(failed, at("09:58")).isChange)
        assertEquals("changed: 1 shift removed", changed.checked(calendar(), at("09:58")).result)
    }

    @Test
    fun `seeing one change leaves a newer one unseen`() {
        val newer = changed.after("09:58", calendar("a", "b"))
        val old = changed.unseenChange!!.id
        assertEquals("Calendar changed, 9:58 | Last checked 9:58", newer.swiped(old, at("09:58")).says("09:58"))
        // "No new changes" was on screen when the change arrived.
        assertEquals(changed, changed.swiped(null, at("09:58")))
    }

    @Test
    fun `two failures in a row show, and a success clears them`() {
        val once = quiet.after("09:54", failed)
        assertEquals("No new changes | Last checked 7:00", once.says("09:54"))
        val twice = once.after("09:55", failed)
        assertEquals("Last 2 connections failed | Last checked 7:00", twice.says("09:55"))
        assertEquals("No new changes | Last checked 9:56", twice.after("09:56", calendar()).says("09:56"))
    }

    @Test
    fun `a failure never hides a change`() {
        val lost = changed.after("09:58", failed).after("09:59", failed)
        assertEquals("Calendar changed, 9:56 | Last checked 9:57. Last 2 connections failed", lost.says("09:59"))
        val stopped = changed.after("09:58", loginStopped)
        assertEquals("Calendar changed, 9:56 | Last checked 9:57. Login failed, open app", stopped.says("09:58"))
    }

    @Test
    fun `a change made during an outage is caught afterwards`() {
        val back = quiet.after("09:54", failed).after("09:55", failed).checked(calendar("a"), at("09:56"))
        assertTrue(back.isChange)
    }

    @Test
    fun `a stopped login ends checking and isn't a failed connection`() {
        val stopped = quiet.after("09:54", loginStopped)
        assertEquals("Login failed, open app | Last checked 7:00", stopped.says("09:54"))
        assertFalse(stopped.mayCheck(at("09:55")))
        assertEquals(0, stopped.failuresInRow)
        assertTrue(stopped.after("10:10", calendar()).mayCheck(at("10:29")))
    }

    @Test
    fun `a new day alerts only if there is work, and clears yesterday's change`() {
        val work = changed.checked(calendar("z", day = monday), at("07:00", monday))
        assertTrue(work.isChange)
        assertEquals("Calendar changed, 7:00 | Last checked 7:00", work.state.says("07:00", monday))
        val free = changed.checked(calendar(day = monday), at("07:00", monday))
        assertFalse(free.isChange)
        assertEquals("No new changes | Last checked 7:00", free.state.says("07:00", monday))
    }

    @Test
    fun `a time from another day says so`() {
        val lost = changed.after("07:00", failed, monday).after("07:01", failed, monday)
        assertEquals("Calendar changed, Sun 9:56 | Last checked Sun 9:57. Last 2 connections failed", lost.says("07:01", monday))
    }

    @Test
    fun `pausing stops checks until the next morning`() {
        val paused = changed.paused(at("10:10"), zone)
        assertEquals("Paused until tomorrow | Tap to make changes", paused.says("10:10"))
        val later = paused.alarmFired(at("15:00"))
        assertFalse(later.mayCheck(at("15:00")))
        val morning = later.alarmFired(at("07:00", monday))
        assertTrue(morning.mayCheck(at("07:00", monday)))
        assertNull(morning.pausedUntil)
    }

    @Test
    fun `a check that ends after pausing is ignored`() {
        val late = quiet.paused(at("09:54"), zone).checked(calendar("a"), at("09:54"))
        assertFalse(late.isChange)
        assertNull(late.state.unseenChange)
        // So resuming still finds the change.
        assertTrue(late.state.resumed().checked(calendar("a"), at("09:55")).isChange)
    }

    @Test
    fun `resuming shows a login problem again`() {
        val stopped = quiet.after("09:54", loginStopped).paused(at("10:00"), zone)
        assertEquals("Login failed, open app | Last checked 7:00", stopped.resumed().says("10:05"))
    }

    @Test
    fun `a swiped headline comes back at the next scheduled time`() {
        for (state in listOf(quiet, quiet.after("09:00", loginStopped), quiet.paused(at("09:00"), zone))) {
            val swiped = state.swiped(null, at("09:10"))
            assertTrue(swiped.hidden)
            assertFalse(swiped.alarmFired(at("09:29")).hidden)
        }
        assertFalse(quiet.swiped(null, at("09:10")).after("09:11", calendar("a")).hidden)
    }

    @Test
    fun `saves and reads back`() {
        val state = changed.paused(at("10:10"), zone)
        assertEquals(state, Json.decodeFromString<State>(Json.encodeToString(State.serializer(), state)))
    }
}
