@file:UseSerializers(InstantSerializer::class, LocalDateSerializer::class)

package io.github.sjbrown.lineupwatch.core

import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/** One day of the instructor's calendar, holding only what counts as a change. */
@Serializable
data class Calendar(
    val day: LocalDate,
    val shifts: List<Shift>,
    val availability: List<Availability>,
) {
    /** Availability alone isn't work: it can say "Day Off". */
    val hasWork get() = shifts.isNotEmpty()
}

sealed interface Entry {
    val id: String
    val start: Instant
    val end: Instant
}

@Serializable
data class Shift(
    override val id: String,
    override val start: Instant,
    override val end: Instant,
    val label: String?,
    val locationId: String?,
    val lesson: Lesson?,
) : Entry {
    /** The name the portal shows. */
    val title get() = lesson?.name ?: label ?: "Shift"
}

@Serializable
data class Lesson(
    val groupId: String?,
    val name: String?,
    val activityId: String?,
    val locationId: String?,
    val levels: List<String>,
    /** Booked with this instructor by request. */
    val requested: Boolean,
    val guests: List<Guest>,
)

@Serializable
data class Guest(val name: String, val levels: List<String>)

@Serializable
data class Availability(
    override val id: String,
    override val start: Instant,
    override val end: Instant,
    val typeId: String?,
) : Entry

/** What changed since [earlier], in words for the log. Empty if nothing did. */
fun Calendar.changesSince(earlier: Calendar): List<String> =
    changes("shift", earlier.shifts, shifts) + changes("availability block", earlier.availability, availability)

private fun changes(noun: String, before: List<Entry>, after: List<Entry>): List<String> {
    val old = before.associateBy { it.id }
    val new = after.associateBy { it.id }
    fun count(n: Int, verb: String) = if (n == 0) null else "$n $noun${if (n == 1) "" else "s"} $verb"
    return listOfNotNull(
        count((new.keys - old.keys).size, "added"),
        count((old.keys - new.keys).size, "removed"),
        count(new.count { (id, entry) -> id in old && old[id] != entry }, "edited"),
    )
}
