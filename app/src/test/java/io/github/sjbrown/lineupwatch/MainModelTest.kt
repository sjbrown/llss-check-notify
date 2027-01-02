package io.github.sjbrown.lineupwatch

import android.app.Application
import android.os.Looper
import io.github.sjbrown.lineupwatch.MainModel.Screen
import io.github.sjbrown.lineupwatch.core.Calendar
import io.github.sjbrown.lineupwatch.portal.CheckResult
import io.github.sjbrown.lineupwatch.portal.Outcome
import io.github.sjbrown.lineupwatch.portal.SavedLogin
import io.github.sjbrown.lineupwatch.portal.Token
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainModelTest {
    private val token = Token("token", Instant.MAX)
    private val works = Outcome.Success(Calendar(LocalDate.of(2026, 12, 27), emptyList(), emptyList()))
    private val wrongPassword = Outcome.LoginStopped("wrong username or password", wrongPassword = true)
    private var outcome: Outcome = works

    private val model = MainModel(RuntimeEnvironment.getApplication() as Application, { login, _, _ ->
        val isLoggedIn = outcome !is Outcome.LoginStopped
        CheckResult(outcome, if (isLoggedIn) login.copy(token = token) else login, emptyList())
    })

    private fun finishCheck() {
        val end = System.currentTimeMillis() + 5_000
        while (model.busy && System.currentTimeMillis() < end) {
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertFalse(model.busy)
    }

    private fun logIn() {
        model.logIn("user", "password")
        finishCheck()
    }

    @Test
    fun theDisclaimerComesBackBeforeEveryLogin() {
        assertEquals(Screen.DISCLAIMER, model.screen)
        model.acceptDisclaimer()
        assertEquals(Screen.LOGIN, model.screen)
        logIn()
        assertEquals(Screen.TODAY, model.screen)
        model.logOut()
        assertEquals(Screen.DISCLAIMER, model.screen)
    }

    @Test
    fun aMistypedPasswordDoesNotRepeatTheDisclaimer() {
        model.acceptDisclaimer()
        outcome = wrongPassword
        logIn()
        assertEquals(Screen.LOGIN, model.screen)
        outcome = works
        logIn()
        assertEquals(Screen.TODAY, model.screen)
    }

    @Test
    fun aLoginThatStopsWorkingLeadsBackToTheDisclaimer() {
        model.acceptDisclaimer()
        logIn()
        outcome = wrongPassword
        model.check()
        finishCheck()
        assertEquals(Screen.DISCLAIMER, model.screen)
    }

    @Test
    fun aFailedCheckAfterLoggingInStaysOnToday() {
        model.acceptDisclaimer()
        logIn()
        outcome = Outcome.Failed("timed out")
        model.check()
        finishCheck()
        assertEquals(Screen.TODAY, model.screen)
    }
}
