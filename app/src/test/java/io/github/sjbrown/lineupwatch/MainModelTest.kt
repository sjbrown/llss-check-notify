package io.github.sjbrown.lineupwatch

import android.os.Looper
import io.github.sjbrown.lineupwatch.MainModel.Screen
import io.github.sjbrown.lineupwatch.core.Outcome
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
    private val wrongPassword = Outcome.LoginStopped("wrong username or password", wrongPassword = true)
    private val fake = FakeWatcher()
    private val model = MainModel(RuntimeEnvironment.getApplication())

    private fun logIn(outcome: Outcome) {
        fake.outcome = outcome
        model.logIn("user", "password")
        val end = System.currentTimeMillis() + 5_000
        while (model.loggingIn && System.currentTimeMillis() < end) {
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertFalse(model.loggingIn)
    }

    @Test
    fun theDisclaimerComesBackBeforeEveryLogin() {
        assertEquals(Screen.DISCLAIMER, model.screen)
        model.acceptDisclaimer()
        assertEquals(Screen.LOGIN, model.screen)
        logIn(fake.calendar())
        assertEquals(Screen.SETUP, model.screen)
        model.finishSetup()
        assertEquals(Screen.HOME, model.screen)
        model.logOut()
        assertEquals(Screen.DISCLAIMER, model.screen)
    }

    @Test
    fun aMistypedPasswordDoesNotRepeatTheDisclaimer() {
        model.acceptDisclaimer()
        logIn(wrongPassword)
        assertEquals(Screen.LOGIN, model.screen)
        assertEquals("The portal says the username or password is wrong.", model.problem)
        logIn(fake.calendar())
        assertEquals(Screen.SETUP, model.screen)
    }

    @Test
    fun aLoginThatStopsWorkingLeadsBackToTheDisclaimer() {
        fake.setUp()
        assertEquals(Screen.HOME, model.screen)
        fake.alarm("09:54", wrongPassword)
        assertEquals(Screen.DISCLAIMER, model.screen)
        model.acceptDisclaimer()
        logIn(fake.calendar())
        assertEquals("setup isn't repeated", Screen.HOME, model.screen)
    }

    @Test
    fun aFailedCheckStaysOnHome() {
        fake.setUp()
        fake.alarm("09:54", Outcome.Failed("timed out"))
        assertEquals(Screen.HOME, model.screen)
    }
}
