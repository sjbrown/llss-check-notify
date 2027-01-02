@file:UseSerializers(InstantSerializer::class)

package io.github.sjbrown.lineupwatch.core

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/** How a check ended. */
sealed interface Outcome {
    data class Success(val calendar: Calendar) : Outcome

    /** Nothing is known about the calendar. The next check may work. */
    data class Failed(val reason: String) : Outcome

    /** The user must log in again before any more checks. */
    data class LoginStopped(val reason: String, val wrongPassword: Boolean) : Outcome
}

/**
 * Everything the notification depends on. Each function returns the state after one event,
 * so the same events always lead to the same notification.
 */
@Serializable
data class State(
    /** The user has logged in and seen the test notification. */
    val ready: Boolean = false,
    val pausedUntil: Instant? = null,
    val loginStopped: Boolean = false,
    val lastSuccess: LastCheck? = null,
    val unseenChange: Change? = null,
    val failuresInRow: Int = 0,
    /** Swiped away until the next scheduled time. */
    val hidden: Boolean = false,
    val schedule: Schedule = Schedule(),
    val checkCount: Long = 0,
) {
    fun isPaused(now: Instant) = pausedUntil != null && now < pausedUntil

    fun mayCheck(now: Instant) = ready && !loginStopped && !isPaused(now)

    /** A scheduled time arrived, whether or not a check follows. */
    fun alarmFired(now: Instant) = copy(hidden = false, pausedUntil = pausedUntil.takeIf { isPaused(now) })

    fun paused(now: Instant, zone: ZoneId) =
        copy(pausedUntil = schedule.firstCheckAfterDay(now.atZone(zone).toLocalDate(), zone), hidden = false)

    fun resumed() = copy(pausedUntil = null, hidden = false)

    /** [changeId] is the change that was on screen, so a newer one stays unseen. */
    fun swiped(changeId: Long?, now: Instant) = when {
        changeId != null -> seen(changeId)
        headline(now) == Headline.CHANGED -> this
        else -> copy(hidden = true)
    }

    fun seen(changeId: Long?) = if (changeId != null && unseenChange?.id == changeId) copy(unseenChange = null) else this

    fun checked(outcome: Outcome, now: Instant): Decision {
        val next = copy(checkCount = checkCount + 1)
        val id = next.checkCount
        return when {
            isPaused(now) -> Decision(next, "ignored, because checking is paused")
            outcome is Outcome.Failed -> Decision(next.copy(failuresInRow = failuresInRow + 1), "failed: ${outcome.reason}")
            outcome is Outcome.LoginStopped -> Decision(next.copy(loginStopped = true), "login stopped: ${outcome.reason}")
            else -> next.succeeded((outcome as Outcome.Success).calendar, now, id)
        }
    }

    private fun succeeded(calendar: Calendar, now: Instant, id: Long): Decision {
        val earlier = lastSuccess?.calendar?.takeIf { it.day == calendar.day }
        val changes = when {
            earlier != null -> calendar.changesSince(earlier)
            calendar.hasWork -> listOf("first check of the day, and there is work")
            else -> emptyList()
        }
        val state = copy(
            loginStopped = false,
            failuresInRow = 0,
            lastSuccess = LastCheck(id, now, calendar),
            unseenChange = when {
                changes.isNotEmpty() -> Change(id, now)
                earlier == null -> null // Yesterday's change no longer matters.
                else -> unseenChange
            },
            hidden = hidden && changes.isEmpty(),
        )
        val result = when {
            changes.isNotEmpty() -> "changed: ${changes.joinToString(", ")}"
            earlier == null -> "first check of the day, no work"
            else -> "no change"
        }
        return Decision(state, result, isChange = changes.isNotEmpty())
    }

    /** The highest row that applies, in the order of the requirements. */
    fun headline(now: Instant) = when {
        isPaused(now) -> Headline.PAUSED
        unseenChange != null -> Headline.CHANGED
        loginStopped -> Headline.LOGIN_FAILED
        failuresInRow >= 2 -> Headline.NO_CONNECTION
        else -> Headline.NO_CHANGES
    }
}

@Serializable
data class LastCheck(val id: Long, val time: Instant, val calendar: Calendar)

@Serializable
data class Change(val id: Long, val time: Instant)

class Decision(val state: State, val result: String, val isChange: Boolean = false)

enum class Headline { PAUSED, CHANGED, LOGIN_FAILED, NO_CONNECTION, NO_CHANGES }
