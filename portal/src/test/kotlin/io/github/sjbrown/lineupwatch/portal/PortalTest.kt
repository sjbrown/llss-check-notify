package io.github.sjbrown.lineupwatch.portal

import io.github.sjbrown.lineupwatch.core.Outcome
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.CODE
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.COOKIE
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.ID_TOKEN
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.LOGIN_STATE
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.PASSWORD
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.RESUME_STATE
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.TOKEN
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.USERNAME
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.dropped
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.html
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.json
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.redirect
import io.github.sjbrown.lineupwatch.portal.FakePortal.Companion.silent
import java.net.URLEncoder
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalTest {
    private val now = Instant.parse("2026-12-27T16:54:00Z")
    private val day = LocalDate.of(2026, 12, 27)
    private val fake = FakePortal()
    private val new = SavedLogin(USERNAME, PASSWORD)
    private val loggedIn = new.copy(token = Token(TOKEN, now.plus(Duration.ofDays(3))), employeeId = "55")

    private val fullLogin = listOf(
        "GET /authorize", "GET /u/login", "POST /u/login", "GET /authorize/resume", "POST /oauth/token", "employee", "calendar",
    )

    @After
    fun close() = fake.close()

    /** Every check also searches its log for secrets. */
    private fun check(
        login: SavedLogin, limit: Duration = Duration.ofSeconds(20), requestLimit: Duration = Duration.ofSeconds(10),
    ): CheckResult {
        val portal = Portal(fake.config, Clock.fixed(now, ZoneOffset.UTC), requestLimit, Duration.ofMillis(20))
        val result = portal.check(login, day, ZoneId.of("America/Denver"), limit)
        val log = result.exchanges.toString()
        for (secret in listOf(USERNAME, PASSWORD, TOKEN, ID_TOKEN, CODE, COOKIE, LOGIN_STATE, RESUME_STATE)) {
            assertFalse("$secret is in the log", secret in log)
            assertFalse("$secret is in the log", URLEncoder.encode(secret, "UTF-8") in log)
        }
        return result
    }

    private fun answer(path: String, vararg answers: MockResponse?) {
        fake.override = { requested, count -> if (requested == path) answers.getOrElse(count - 1) { answers.last() } else null }
    }

    private fun failure(result: CheckResult) = (result.outcome as Outcome.Failed).reason
    private fun stopped(result: CheckResult) = result.outcome as Outcome.LoginStopped

    @Test
    fun `logs in and reads the calendar`() {
        val result = check(new)
        assertEquals("Stand-by Pay", (result.outcome as Outcome.Success).calendar.shifts.single().title)
        assertEquals(Token(TOKEN, now.plusSeconds(432000)), result.login.token)
        assertEquals("55", result.login.employeeId)
        assertEquals(fullLogin, fake.requests.toList())
        assertEquals(7, result.exchanges.size)
    }

    @Test
    fun `asks for the whole local day, and no birthdays`() {
        val request = check(loggedIn).exchanges.single().requestBody
        assertTrue(""""from":"2026-12-27T07:00:00.000Z","to":"2026-12-28T06:59:59.999Z"""" in request)
        assertFalse("birthday" in request)
    }

    @Test
    fun `uses the saved token while it has more than a day left`() {
        assertTrue(check(loggedIn).outcome is Outcome.Success)
        assertEquals(listOf("calendar"), fake.requests.toList())
    }

    @Test
    fun `renews a token on its last day, and keeps using it if that fails`() {
        val old = loggedIn.copy(token = Token(TOKEN, now.plus(Duration.ofHours(5))))
        assertEquals(now.plusSeconds(432000), check(old).login.token!!.expiresAt)

        answer("GET /authorize", dropped())
        val result = check(old)
        assertTrue(result.outcome is Outcome.Success)
        assertEquals(old.token, result.login.token)
    }

    @Test
    fun `a wrong password is sent once and stops the login`() {
        val result = stopped(check(new.copy(password = "wrong-password")))
        assertTrue(result.wrongPassword)
        assertEquals(1, fake.count("POST /u/login"))
    }

    @Test
    fun `a CAPTCHA or extra question stops the login before the password is sent`() {
        for (input in listOf("""<input type="hidden" name="captcha" value="">""", """<input name="otp" type="text">""")) {
            fake.loginInputs = input
            assertFalse(stopped(check(new)).wrongPassword)
        }
        answer("GET /u/login", html("<h1>Something new</h1>"))
        stopped(check(new))
        assertEquals(0, fake.count("POST /u/login"))
    }

    @Test
    fun `the password is never sent to another website`() {
        answer("GET /authorize", redirect("https://example.com/u/login?state=x"))
        assertEquals("the login moved to another website", stopped(check(new)).reason)
        assertEquals(listOf("GET /authorize"), fake.requests.toList())
    }

    @Test
    fun `an extra step or a blocked account after the password stops the login`() {
        answer("GET /authorize/resume", html("<h1>Enter the code we sent you</h1>"))
        assertEquals("the login needs another step", stopped(check(new)).reason)
        answer("POST /u/login", html("""<span data-error-code="user-blocked">""", 400))
        assertEquals("the login was refused (user-blocked)", stopped(check(new)).reason)
    }

    @Test
    fun `a login answering a different request is refused`() {
        answer("GET /authorize/resume", redirect("https://staffportal.mtnhub.io/?code=$CODE&state=forged"))
        assertEquals("the login answered a different request", stopped(check(new)).reason)
        assertEquals(0, fake.count("POST /oauth/token"))
    }

    @Test
    fun `a login server fault is a failed check, not a stopped login`() {
        for (path in fullLogin.take(5)) {
            answer(path, html("Down", 503))
            assertTrue(path, "HTTP 503" in failure(check(new)))
        }
    }

    @Test
    fun `logs in again when the portal rejects the saved token`() {
        val result = check(loggedIn.copy(token = Token("expired-token", now.plus(Duration.ofDays(3)))))
        assertTrue(result.outcome is Outcome.Success)
        assertEquals(listOf("calendar") + fullLogin, fake.requests.toList())
    }

    @Test
    fun `waits an hour when the portal rejects a new token too`() {
        fake.tokenWorks = { false }
        val first = check(loggedIn)
        assertEquals("the portal rejected the login", failure(first))
        assertEquals(now.plus(Duration.ofHours(1)), first.login.noLoginBefore)

        failure(check(first.login))
        assertEquals("one login, not two", 1, fake.count("POST /u/login"))

        fake.tokenWorks = { true }
        val fixed = check(first.login)
        assertTrue(fixed.outcome is Outcome.Success)
        assertNull(fixed.login.noLoginBefore)
    }

    @Test
    fun `a bad calendar answer is a failed check`() {
        val bad = mapOf(
            json("""{"errors":[{"message":"x"}],"data":null}""") to "the portal reported an error",
            json("""{"errors":[{"message":"x"}]}""", 500) to "HTTP 500",
            html("<h1>Sign in to Wi-Fi</h1>") to "not JSON",
            redirect("https://example.com/") to "HTTP 302",
        )
        for ((response, reason) in bad) {
            answer("calendar", response)
            assertEquals(reason, failure(check(loggedIn)))
        }
    }

    @Test
    fun `tries again after a dropped connection`() {
        answer("calendar", dropped(), dropped(), null)
        assertTrue(check(loggedIn).outcome is Outcome.Success)
        answer("GET /authorize", dropped(), null)
        assertTrue(check(new).outcome is Outcome.Success)
    }

    @Test
    fun `tries again when one request gets no answer`() {
        answer("calendar", silent(), null)
        assertTrue(check(loggedIn, requestLimit = Duration.ofMillis(500)).outcome is Outcome.Success)
    }

    @Test
    fun `a password without an answer isn't sent again in the same check`() {
        for (response in listOf(dropped(), silent())) {
            answer("POST /u/login", response)
            val before = fake.count("POST /u/login")
            failure(check(new, requestLimit = Duration.ofMillis(500)))
            assertEquals(before + 1, fake.count("POST /u/login"))
        }
    }

    @Test
    fun `a check ends on time and keeps the new token`() {
        answer("calendar", silent())
        val started = System.nanoTime()
        val result = check(new, limit = Duration.ofSeconds(3))
        assertTrue(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(4))
        assertTrue("no answer within 3 seconds" in failure(result))
        assertEquals(TOKEN, result.login.token!!.value)
    }

    @Test
    fun `hides secrets when printed`() {
        assertFalse(TOKEN in loggedIn.toString() || PASSWORD in loggedIn.toString() || TOKEN in loggedIn.token.toString())
    }
}
