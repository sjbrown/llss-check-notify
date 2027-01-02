package io.github.sjbrown.lineupwatch.alarmtest

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.ZonedDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the whole chain with real Android alarms, on a phone or an emulator. */
@RunWith(AndroidJUnit4::class)
class AlarmTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    @Before
    fun setUp() {
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName, Manifest.permission.POST_NOTIFICATIONS,
        )
        tearDown()
    }

    @After
    fun tearDown() {
        Alarms.stop(context)
        Log.clear(context)
    }

    @Test
    fun anAlarmIsLoggedAndSetsTheNextOne() {
        val planned = ZonedDateTime.now().plusSeconds(3).withNano(0)
        Alarms.set(context, planned)
        waitFor("the request to finish") { Log.entries(context).any { it.event.name.startsWith("NETWORK") } }

        val fired = Log.entries(context).single { it.event == Event.FIRED }
        assertEquals(planned.toInstant(), fired.planned.toInstant())
        assertTrue("was ${fired.secondsLate} s late", fired.secondsLate <= Summary.LATE_SECONDS)
        assertTrue(Alarms.next(context)!!.isAfter(planned))

        // Any network result will do, but Android refusing to start the service won't.
        val result = Log.entries(context).single { it.event.name.startsWith("NETWORK") }
        assertTrue(result.detail, result.detail.endsWith(" ms"))

        val manager = context.getSystemService(NotificationManager::class.java)
        fun texts() = manager.activeNotifications.map { it.notification.extras.getString(Notification.EXTRA_TEXT).orEmpty() }
        waitFor("one notification with the result") { texts().singleOrNull()?.startsWith("Last alarm") == true }
    }

    @Test
    fun aStoppedTestLogsNothing() {
        Alarms.set(context, ZonedDateTime.now().plusSeconds(2))
        Alarms.stop(context)
        Thread.sleep(4_000)
        assertTrue(Log.entries(context).isEmpty())
    }

    @Test
    fun theScreenOpens() {
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent)
        instrumentation.waitForIdleSync()
        assertTrue(!activity.isFinishing)
        activity.finish()
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 40_000
        while (!condition()) {
            if (System.currentTimeMillis() > end) {
                throw AssertionError("Timed out waiting for $what. Log:\n${Log.text(context)}")
            }
            Thread.sleep(250)
        }
    }
}
