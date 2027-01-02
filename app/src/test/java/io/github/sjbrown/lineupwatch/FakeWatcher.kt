package io.github.sjbrown.lineupwatch

import io.github.sjbrown.lineupwatch.core.Calendar
import io.github.sjbrown.lineupwatch.core.Outcome
import io.github.sjbrown.lineupwatch.core.Shift
import io.github.sjbrown.lineupwatch.portal.CheckResult
import io.github.sjbrown.lineupwatch.portal.Exchange
import io.github.sjbrown.lineupwatch.portal.Token
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.robolectric.RuntimeEnvironment

/** The real app with an invented portal and a clock that only moves when told to. */
class FakeWatcher {
    private val app = RuntimeEnvironment.getApplication() as LineupWatchApp
    private val zone = ZoneId.systemDefault()
    val today: LocalDate = LocalDate.of(2026, 12, 27)

    var now: Instant = at("09:50")
    var fetches = 0
    var outcome: Outcome = calendar()
    var duringFetch: () -> Unit = {}
    var watcher = create()

    /** Starting again reads everything back from storage. */
    fun create() = Watcher(app, Store(app, ReversingVault), object : Clock() {
        override fun instant() = now
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?) = this
    }) { login, _, _, _ ->
        fetches++
        duringFetch()
        val stopped = outcome is Outcome.LoginStopped
        val exchange = Exchange(now, 5, "POST", "https://api.example.com", emptyList(), "", 200, emptyList(), "response $fetches", null)
        CheckResult(outcome, if (stopped) login else login.copy(token = Token("token", Instant.MAX)), listOf(exchange))
    }.also { app.watcher = it }

    fun at(time: String, day: LocalDate = today): Instant = day.atTime(LocalTime.parse(time)).atZone(zone).toInstant()

    fun calendar(vararg shifts: String, day: LocalDate = today) =
        Outcome.Success(Calendar(day, shifts.map { Shift(it, at("10:00", day), at("11:00", day), it, null, null) }, emptyList()))

    fun setUp() {
        check(watcher.logIn("user", "secret-password") == null)
        watcher.finishSetup()
    }

    /** What an alarm does, without the service. */
    fun alarm(time: String, outcome: Outcome, day: LocalDate = today) {
        now = at(time, day)
        this.outcome = outcome
        if (watcher.alarmFired(now)) watcher.check()
    }
}

/** Android's key storage doesn't exist in unit tests. The emulator test uses the real one. */
private object ReversingVault : Vault {
    override fun encrypt(text: String) = text.encodeToByteArray().reversedArray()
    override fun decrypt(data: ByteArray) = data.reversedArray().decodeToString()
}
