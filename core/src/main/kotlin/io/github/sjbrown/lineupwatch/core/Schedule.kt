package io.github.sjbrown.lineupwatch.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.Serializable

/** When to check. The defaults are 7:00 am to 4:01 pm every day. */
@Serializable
data class Schedule(
    val days: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    val startHour: Int = 7,
    val endHour: Int = 16,
    val minutes: Set<Int> = setOf(54, 55, 56, 57, 58, 59, 0, 1, 29, 30),
    /** Each phone keeps its own delay, so they don't all reach the portal at once. */
    val staggerSeconds: Int = 0,
) {
    init {
        require(days.isNotEmpty() && minutes.isNotEmpty() && startHour < endHour)
    }

    fun checksOn(day: LocalDate, zone: ZoneId): List<Instant> {
        if (day.dayOfWeek !in days) return emptyList()
        // The last check is a minute after the end, to catch a change made on the hour.
        val end = LocalTime.of(endHour, 1)
        return (startHour..endHour)
            .flatMap { hour -> minutes.sorted().map { LocalTime.of(hour, it) } }
            .filter { it <= end }
            .map { day.atTime(it).atZone(zone).toInstant().plusSeconds(staggerSeconds.toLong()) }
    }

    fun nextAfter(time: Instant, zone: ZoneId): Instant = upcoming(time.atZone(zone).toLocalDate(), zone).first { it > time }

    fun firstCheckAfterDay(day: LocalDate, zone: ZoneId): Instant = upcoming(day.plusDays(1), zone).first()

    /** Two weeks is enough to reach any weekday, even when a day has no checks left. */
    private fun upcoming(from: LocalDate, zone: ZoneId) =
        (0L..14).asSequence().flatMap { checksOn(from.plusDays(it), zone) }
}
