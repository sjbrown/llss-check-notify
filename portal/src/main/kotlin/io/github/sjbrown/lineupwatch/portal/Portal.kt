package io.github.sjbrown.lineupwatch.portal

import io.github.sjbrown.lineupwatch.core.Answer
import io.github.sjbrown.lineupwatch.core.Calendar
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import okhttp3.OkHttpClient

sealed interface Outcome {
    data class Success(val calendar: Calendar) : Outcome

    /** Nothing is known about the calendar. The next check may work. */
    data class Failed(val reason: String) : Outcome

    /** The user must log in again before any more checks. */
    data class LoginStopped(val reason: String, val wrongPassword: Boolean) : Outcome
}

class CheckResult(
    val outcome: Outcome,
    /** Save this even after a failure, because it can hold a new token. */
    val login: SavedLogin,
    val exchanges: List<Exchange>,
)

/** Fetches the calendar, logging in when needed. */
class Portal(
    private val config: PortalConfig = PortalConfig(),
    private val clock: Clock = Clock.systemUTC(),
    private val limit: Duration = Duration.ofSeconds(45),
    private val requestLimit: Duration = Duration.ofSeconds(15),
    private val retryPause: Duration = Duration.ofSeconds(2),
) {
    private val http = OkHttpClient()

    /**
     * Blocks for at most [limit]. The work runs on its own thread, because looking up a server's
     * address can't be interrupted, and took over 3 minutes in the alarm test.
     */
    fun check(login: SavedLogin, day: LocalDate, zone: ZoneId): CheckResult {
        val check = Check(login, day, zone)
        val done = CountDownLatch(1)
        thread(isDaemon = true, name = "portal-check") {
            check.run()
            done.countDown()
        }
        done.await(limit.toMillis(), TimeUnit.MILLISECONDS)
        return check.finish()
    }

    private inner class Check(@Volatile private var login: SavedLogin, private val day: LocalDate, private val zone: ZoneId) {
        private val connection = Connection(http, clock, limit, requestLimit)
        private val api = CalendarApi(config, connection)
        @Volatile private var outcome: Outcome? = null
        @Volatile private var lastError: String? = null

        init {
            connection.secrets.add(login.username)
            connection.secrets.add(login.password)
        }

        fun run() {
            outcome = try {
                fetch()
            } catch (_: TimeUp) {
                null
            } catch (e: IOException) {
                Outcome.Failed(describe(e))
            } catch (e: RuntimeException) {
                Outcome.Failed("unexpected error: ${e.javaClass.simpleName}")
            }
        }

        fun finish(): CheckResult {
            val outcome = outcome ?: Outcome.Failed(
                "no answer within ${limit.toSeconds()} seconds" + lastError?.let { " ($it)" }.orEmpty(),
            )
            connection.close()
            return CheckResult(outcome, login, connection.exchanges())
        }

        private fun fetch(): Outcome {
            val saved = login.token?.takeIf { it.expiresAt.isAfter(clock.instant()) }
            var token = saved
            var isNew = false
            if (needsRenewal(saved) && mayLogIn()) {
                // With a working token there is no need to spend the whole check on renewing it.
                when (val result = logIn(retry = saved == null)) {
                    is LoginResult.LoggedIn -> { token = result.token; isNew = true }
                    is LoginResult.Stopped -> return stopped(result)
                    is LoginResult.Failed -> if (saved == null) return Outcome.Failed(result.reason)
                }
            }
            if (token == null) return Outcome.Failed("the portal rejected the last login, so waiting before the next one")

            var answer = read(token)
            if (answer == Answer.TokenRejected && !isNew && mayLogIn()) {
                when (val result = logIn(retry = true)) {
                    is LoginResult.LoggedIn -> { isNew = true; answer = read(result.token) }
                    is LoginResult.Stopped -> return stopped(result)
                    is LoginResult.Failed -> return Outcome.Failed(result.reason)
                }
            }
            if (answer == Answer.TokenRejected && isNew) {
                login = login.copy(noLoginBefore = clock.instant().plus(LOGIN_HOLD))
            }
            return when (answer) {
                is Answer.Valid -> {
                    login = login.copy(noLoginBefore = null)
                    Outcome.Success(answer.value)
                }
                is Answer.Invalid -> Outcome.Failed(answer.reason)
                Answer.TokenRejected -> Outcome.Failed("the portal rejected the login")
            }
        }

        private fun needsRenewal(token: Token?) = token == null || token.expiresAt.isBefore(clock.instant().plus(RENEW_EARLY))

        private fun mayLogIn() = login.noLoginBefore?.isAfter(clock.instant()) != true

        private fun stopped(result: LoginResult.Stopped) = Outcome.LoginStopped(result.reason, result.wrongPassword)

        private fun logIn(retry: Boolean): LoginResult {
            val auth = Auth0Login(config, connection, clock)
            val attempt = { auth.logIn(login.username, login.password) }
            val result = try {
                if (retry) retrying({ !auth.passwordSent }, attempt) else attempt()
            } catch (e: IOException) {
                LoginResult.Failed(describe(e))
            }
            // Looked up again after each login, in case it changed.
            if (result is LoginResult.LoggedIn) login = login.copy(token = result.token, employeeId = null)
            return result
        }

        private fun read(token: Token): Answer<Calendar> {
            val employee = login.employeeId ?: when (val answer = retrying { api.employeeId(token) }) {
                is Answer.Valid -> answer.value.also { login = login.copy(employeeId = it) }
                is Answer.Invalid -> return answer
                Answer.TokenRejected -> return Answer.TokenRejected
            }
            return retrying { api.calendar(token, employee, day, zone) }
        }

        /** Tries again after a connection problem, until time runs out. */
        private fun <T> retrying(allowed: () -> Boolean = { true }, attempt: () -> T): T {
            while (true) {
                try {
                    return attempt()
                } catch (e: IOException) {
                    lastError = describe(e)
                    if (!allowed()) throw e
                    if (connection.millisLeft() <= retryPause.toMillis()) throw TimeUp()
                    Thread.sleep(retryPause.toMillis())
                }
            }
        }
    }

    private companion object {
        val RENEW_EARLY: Duration = Duration.ofDays(1)
        val LOGIN_HOLD: Duration = Duration.ofHours(1)
    }
}
