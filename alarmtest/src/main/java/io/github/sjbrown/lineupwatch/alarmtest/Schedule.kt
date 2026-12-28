package io.github.sjbrown.lineupwatch.alarmtest

import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * LineupWatch's default minutes, but around the clock. A phone lying still
 * overnight sleeps more deeply than one in a pocket, so nights are the harder test.
 */
object Schedule {
    private val MINUTES = setOf(54, 55, 56, 57, 58, 59, 0, 1, 29, 30)

    /** The first scheduled time after [time]. */
    fun nextAfter(time: ZonedDateTime): ZonedDateTime {
        var next = time.truncatedTo(ChronoUnit.MINUTES)
        do next = next.plusMinutes(1) while (next.minute !in MINUTES)
        return next
    }

    /** Scheduled times after [start], up to and including [end]. */
    fun between(start: ZonedDateTime, end: ZonedDateTime): List<ZonedDateTime> =
        generateSequence(nextAfter(start)) { nextAfter(it) }
            .takeWhile { !it.isAfter(end) }
            .toList()
}
