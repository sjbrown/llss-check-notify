package io.github.sjbrown.lineupwatch.alarmtest

import android.content.Context
import java.io.File
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class Event {
    /** The alarm went off. */
    FIRED,

    /** The alarm for this time never went off. */
    MISSED,

    /** The request made after the alarm finished. */
    NETWORK_OK,
    NETWORK_FAILED,
}

/** One line of the log. [planned] says which alarm it belongs to. */
data class Entry(
    val planned: ZonedDateTime,
    val event: Event,
    val at: ZonedDateTime,
    val detail: String,
) {
    val secondsLate: Long get() = Duration.between(planned, at).seconds

    fun toCsv(): String =
        listOf(format(planned), event.name, format(at), secondsLate, detail.replace(Regex("[,\r\n]+"), " "))
            .joinToString(",")

    companion object {
        const val HEADER = "planned,event,at,seconds_late,detail"

        private fun format(time: ZonedDateTime) =
            time.truncatedTo(ChronoUnit.MILLIS).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

        /** Returns null for the header and for a line cut short by a crash. */
        fun fromCsv(line: String): Entry? {
            val parts = line.split(",")
            if (parts.size != 5) return null
            return runCatching {
                Entry(ZonedDateTime.parse(parts[0]), Event.valueOf(parts[1]), ZonedDateTime.parse(parts[2]), parts[4])
            }.getOrNull()
        }
    }
}

data class Summary(
    val planned: Int,
    val missed: Int,
    val late: Int,
    val worstSecondsLate: Long,
    val networkFailed: Int,
    /** The alarm fired, but the app was stopped before the request finished. */
    val unfinished: Int,
) {
    companion object {
        /** The lock screen must be right within a minute or two, so allow a little slack. */
        const val LATE_SECONDS = 10

        fun of(entries: List<Entry>): Summary {
            val fired = entries.filter { it.event == Event.FIRED }
            val missed = entries.count { it.event == Event.MISSED }
            val failed = entries.count { it.event == Event.NETWORK_FAILED }
            return Summary(
                planned = fired.size + missed,
                missed = missed,
                late = fired.count { it.secondsLate > LATE_SECONDS },
                worstSecondsLate = fired.maxOfOrNull { it.secondsLate } ?: 0,
                networkFailed = failed,
                unfinished = fired.size - failed - entries.count { it.event == Event.NETWORK_OK },
            )
        }
    }
}

object Log {
    private fun file(context: Context) = File(context.filesDir, "alarms.csv")

    @Synchronized
    fun add(context: Context, entry: Entry) {
        val file = file(context)
        if (!file.exists()) file.writeText(Entry.HEADER + "\n")
        file.appendText(entry.toCsv() + "\n")
    }

    @Synchronized
    fun text(context: Context): String =
        file(context).takeIf { it.exists() }?.readText() ?: (Entry.HEADER + "\n")

    fun entries(context: Context): List<Entry> = text(context).lines().mapNotNull(Entry::fromCsv)

    @Synchronized
    fun clear(context: Context) {
        file(context).delete()
    }
}
