package io.github.sjbrown.lineupwatch.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** What the notification says. */
data class Notice(val headline: Headline, val title: String, val text: String, val changeId: Long? = null)

private const val LOGIN_FAILED = "Login failed, open app"
private const val CONNECTION_FAILED = "Last 2 connections failed"

fun State.notice(now: Instant, zone: ZoneId): Notice {
    val lastChecked = lastSuccess?.let { "Last checked ${clock(it.time, now, zone)}" } ?: "Not checked yet"
    return when (val headline = headline(now)) {
        Headline.PAUSED -> Notice(headline, "Paused until ${dayName(pausedUntil!!, now, zone)}", "Tap to make changes")
        Headline.CHANGED -> {
            val trouble = if (loginStopped) LOGIN_FAILED else CONNECTION_FAILED.takeIf { failuresInRow >= 2 }
            val title = "Calendar changed, ${clock(unseenChange!!.time, now, zone)}"
            Notice(headline, title, listOfNotNull(lastChecked, trouble).joinToString(". "), unseenChange.id)
        }
        Headline.LOGIN_FAILED -> Notice(headline, LOGIN_FAILED, lastChecked)
        Headline.NO_CONNECTION -> Notice(headline, CONNECTION_FAILED, lastChecked)
        Headline.NO_CHANGES -> Notice(headline, "No new changes", lastChecked)
    }
}

private val TIME = DateTimeFormatter.ofPattern("h:mm")

/** Includes the day unless it is today, so an old time can't be mistaken for a recent one. */
fun clock(time: Instant, now: Instant, zone: ZoneId): String {
    val local = time.atZone(zone)
    val day = if (local.toLocalDate() == now.atZone(zone).toLocalDate()) "" else
        local.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " "
    return day + local.format(TIME)
}

private fun dayName(time: Instant, now: Instant, zone: ZoneId): String {
    val day = time.atZone(zone).toLocalDate()
    return if (day == now.atZone(zone).toLocalDate().plusDays(1)) "tomorrow"
    else day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
}
