package io.github.sjbrown.lineupwatch

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.sjbrown.lineupwatch.core.Outcome
import io.github.sjbrown.lineupwatch.core.State
import io.github.sjbrown.lineupwatch.core.notice
import io.github.sjbrown.lineupwatch.portal.CheckResult
import io.github.sjbrown.lineupwatch.portal.Exchange
import io.github.sjbrown.lineupwatch.portal.LogEntry
import io.github.sjbrown.lineupwatch.portal.LogFile
import io.github.sjbrown.lineupwatch.portal.Portal
import io.github.sjbrown.lineupwatch.portal.SavedLogin
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.Json

typealias Fetch = (login: SavedLogin, day: LocalDate, zone: ZoneId, limit: Duration) -> CheckResult

/** Connects the events on the phone to the state, and the state to the alarm and the notification. */
class Watcher(
    private val context: Context,
    private val store: Store,
    private val clock: Clock = Clock.systemUTC(),
    private val fetch: Fetch = Portal()::check,
) {
    private val alarms = Alarms(context)
    private val notifications = Notifications(context)
    private val phone = Phone(context)
    private val zone get() = ZoneId.systemDefault()

    var state by mutableStateOf(store.readState())
        private set
    var loggedIn by mutableStateOf(store.readLogin() != null)
        private set
    var checking by mutableStateOf(false)
        private set

    /** Changes with each login, so a check that started before it is ignored. */
    private var loginNumber = 0

    val isVisible get() = state.ready && !state.hidden
    val notificationsAllowed get() = notifications.areAllowed
    val batteryUnrestricted get() = phone.batteryUnrestricted

    fun notice() = state.notice(clock.instant(), zone)
    fun notification() = notifications.build(notice(), alert = false)
    fun nextCheck(): Instant {
        val now = clock.instant()
        return state.pausedUntil?.takeIf { it > now } ?: state.schedule.nextAfter(now, zone)
    }

    // ---------- Events ----------

    /** Returns whether to check now. */
    @Synchronized
    fun alarmFired(planned: Instant): Boolean {
        if (!state.ready) return false
        val now = clock.instant()
        // First, so nothing below can break the chain. An alarm a moment early must not repeat itself.
        val isEarly = planned > now && planned < now.plusSeconds(5)
        setAlarm(after = if (isEarly) planned else now)
        update(state.alarmFired(if (isEarly) planned else now))
        return state.mayCheck(now)
    }

    /** A restart or an update removes the notification, and a clock change makes the alarm wrong. */
    @Synchronized
    fun restart(showAgain: Boolean) {
        if (!state.ready) return
        setAlarm(after = clock.instant())
        update(if (showAgain) state.copy(hidden = false) else state)
    }

    @Synchronized
    fun swiped(changeId: Long?) = update(state.swiped(changeId, clock.instant()))

    @Synchronized
    fun seen(changeId: Long?) = update(state.seen(changeId))

    @Synchronized
    fun pause() = update(state.paused(clock.instant(), zone))

    @Synchronized
    fun resume() = update(state.resumed())

    fun sendTest() = notifications.show(notice(), alert = true)

    @Synchronized
    fun finishSetup() {
        update(state.copy(ready = true, hidden = false))
        setAlarm(after = clock.instant())
    }

    @Synchronized
    fun logOut() {
        loginNumber++
        store.saveLogin(null)
        loggedIn = false
        alarms.cancel()
        notifications.cancel()
        update(State(schedule = state.schedule, checkCount = state.checkCount))
    }

    // ---------- Checks. These block for up to CHECK_LIMIT, so never call them on the main thread. ----------

    fun check() {
        val number = synchronized(this) {
            if (checking || !state.mayCheck(clock.instant())) return
            checking = true
            loginNumber
        }
        try {
            val login = store.readLogin()
            val check = if (login != null) request(login) else Request(
                clock.instant(), "", Outcome.LoginStopped("the saved login can’t be read", wrongPassword = false), null, emptyList(),
            )
            synchronized(this) { if (number == loginNumber) finish(check) }
        } finally {
            checking = false
        }
    }

    /** Returns the problem, or null if the login worked. The calendar may still have failed to load. */
    fun logIn(username: String, password: String): String? {
        val check = request(SavedLogin(username, password))
        synchronized(this) {
            val outcome = check.outcome
            if (check.login?.token == null || outcome is Outcome.LoginStopped) {
                val after = state.copy(checkCount = state.checkCount + 1)
                save(after, check.copy(login = null), "login by the user: $outcome")
                return when (outcome) {
                    is Outcome.LoginStopped ->
                        if (outcome.wrongPassword) "The portal says the username or password is wrong."
                        else "Login stopped: ${outcome.reason}."
                    is Outcome.Failed -> "Login didn’t finish: ${outcome.reason}."
                    is Outcome.Success -> "Login didn’t finish."
                }
            }
            loginNumber++
            val isSameUser = store.readLogin()?.username == username
            state = if (isSameUser) state.copy(loginStopped = false)
                else State(ready = state.ready, schedule = state.schedule, checkCount = state.checkCount)
            loggedIn = true
            finish(check)
            return null
        }
    }

    private data class Request(
        val startedAt: Instant,
        val conditions: String,
        val outcome: Outcome,
        val login: SavedLogin?,
        val exchanges: List<Exchange>,
    )

    private fun request(login: SavedLogin): Request {
        val started = clock.instant()
        val conditions = phone.conditions()
        val timer = System.nanoTime()
        if (!phone.waitForNetwork(NETWORK_LIMIT)) {
            return Request(started, conditions, Outcome.Failed("no network"), login, emptyList())
        }
        val left = CHECK_LIMIT.minusNanos(System.nanoTime() - timer)
        val result = fetch(login, started.atZone(zone).toLocalDate(), zone, left)
        return Request(started, conditions, result.outcome, result.login, result.exchanges)
    }

    private fun finish(check: Request) {
        val decision = state.checked(check.outcome, clock.instant())
        save(decision.state, check, decision.result)
        show(alert = decision.isChange)
    }

    private fun save(after: State, check: Request, result: String) {
        val entry = LogEntry(after.checkCount, check.startedAt, clock.instant(), result, check.conditions, check.exchanges)
        store.saveCheck(before = state, after, check.login, entry)
        state = after
    }

    // ---------- Results ----------

    private fun update(new: State) {
        store.saveState(new)
        state = new
        show(alert = false)
    }

    private fun show(alert: Boolean) {
        if (isVisible) notifications.show(notice(), alert) else notifications.cancel()
    }

    private fun setAlarm(after: Instant) = alarms.set(state.schedule.nextAfter(after, zone))

    /** Secrets are already removed. Guest names are not. */
    fun log(): String {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        val phone = "${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
        return Json { prettyPrint = true }.encodeToString(LogFile("LineupWatch $version", phone, zone.id, state, store.readLog()))
    }

    companion object {
        /** Checks are a minute apart, so one always ends before the next. */
        val CHECK_LIMIT: Duration = Duration.ofSeconds(45)
        private val NETWORK_LIMIT: Duration = Duration.ofSeconds(15)
    }
}
