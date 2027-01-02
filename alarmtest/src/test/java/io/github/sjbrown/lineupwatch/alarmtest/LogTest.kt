package io.github.sjbrown.lineupwatch.alarmtest

import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogTest {
    private val planned = ZonedDateTime.parse("2027-01-09T09:54:00-07:00")

    private fun entry(event: Event, secondsLate: Long = 0) =
        Entry(planned, event, planned.plusSeconds(secondsLate), "detail")

    @Test
    fun `an entry survives being saved and read`() {
        val entry = entry(Event.FIRED, 3)
        assertEquals(entry, Entry.fromCsv(entry.toCsv()))
    }

    @Test
    fun `commas and line breaks in an error can't break the file`() {
        val line = entry(Event.NETWORK_FAILED).copy(detail = "a, b\nc").toCsv()
        assertEquals("a  b c", Entry.fromCsv(line)?.detail)
    }

    @Test
    fun `the header and cut off lines are ignored`() {
        assertNull(Entry.fromCsv(Entry.HEADER))
        assertNull(Entry.fromCsv(entry(Event.FIRED).toCsv().take(30)))
    }

    @Test
    fun `summary counts each kind of problem`() {
        val summary = Summary.of(
            listOf(
                entry(Event.FIRED, 1), entry(Event.NETWORK_OK, 2),
                entry(Event.FIRED, 10), entry(Event.NETWORK_FAILED, 12),
                entry(Event.FIRED, 540),
                entry(Event.MISSED, 480),
            ),
        )
        assertEquals(Summary(4, 1, 1, 540, 1, 1), summary)
    }

    @Test
    fun `an empty log has nothing to report`() {
        assertEquals(Summary(0, 0, 0, 0, 0, 0), Summary.of(emptyList()))
    }
}
