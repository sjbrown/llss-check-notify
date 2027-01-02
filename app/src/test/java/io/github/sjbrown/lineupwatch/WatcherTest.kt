package io.github.sjbrown.lineupwatch

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import io.github.sjbrown.lineupwatch.core.Outcome
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatcherTest {
    private val fake = FakeWatcher()
    private val watcher get() = fake.watcher
    private val failed = Outcome.Failed("timed out")
    private val rejected = Outcome.LoginStopped("wrong username or password", wrongPassword = true)

    private val app = RuntimeEnvironment.getApplication()
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))

    private fun shown(): Notification? = notifications.allNotifications.also { assertTrue("${it.size} shown", it.size <= 1) }.singleOrNull()
    private fun title() = shown()?.extras?.getString(Notification.EXTRA_TITLE)
    private fun nextAlarm(): Instant? = alarms.scheduledAlarms.also { assertTrue(it.size <= 1) }.singleOrNull()?.let { Instant.ofEpochMilli(it.triggerAtMs) }
    private fun alerts() = shown()!!.groupAlertBehavior == Notification.GROUP_ALERT_ALL
    private fun nextScheduled(time: String) = fake.at(time).plusSeconds(watcher.state.schedule.staggerSeconds.toLong())

    @Test
    fun nothingHappensUntilTheTestNotificationIsSeen() {
        watcher.logIn("user", "secret-password")
        assertNull(shown())
        assertNull(nextAlarm())
        watcher.finishSetup()
        assertEquals("No new changes", title())
        assertEquals(nextScheduled("09:54"), nextAlarm())
    }

    @Test
    fun aChangeAlertsOnceAndEachAlarmSetsTheNext() {
        fake.setUp()
        fake.alarm("09:55", fake.calendar("a"))
        assertEquals("Calendar changed, 9:55", title())
        assertTrue(alerts())
        assertEquals(watcher.state.schedule.nextAfter(fake.now, java.time.ZoneId.systemDefault()), nextAlarm())
        fake.alarm("09:57", fake.calendar("a"))
        assertEquals("Calendar changed, 9:55", title())
        assertFalse(alerts())
    }

    @Test
    fun aSwipedChangeGivesWayToTheNextHeadline() {
        fake.setUp()
        fake.alarm("09:55", fake.calendar("a"))
        val old = shown()!!.deleteIntent
        fake.alarm("09:56", fake.calendar("a", "b"))
        old.send()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("the swipe was for the older change", "Calendar changed, 9:56", title())
        shown()!!.deleteIntent.send()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("No new changes", title())
    }

    @Test
    fun aSwipedStatusStaysAwayUntilTheNextScheduledTime() {
        fake.setUp()
        watcher.swiped(null)
        assertNull(shown())
        watcher.restart(showAgain = false)
        assertNull(shown())
        fake.alarm("09:54", failed)
        assertEquals("No new changes", title())
    }

    @Test
    fun aRejectedPasswordIsTriedOnceButAlarmsGoOn() {
        fake.setUp()
        fake.alarm("09:54", rejected)
        val fetches = fake.fetches
        assertEquals("Login failed, open app", title())
        watcher.swiped(null)
        fake.alarm("09:56", fake.calendar())
        assertEquals(fetches, fake.fetches)
        assertEquals("Login failed, open app", title())
        assertTrue(nextAlarm()!! > fake.now)
    }

    @Test
    fun pausingStopsChecksUntilTheNextMorning() {
        fake.setUp()
        val fetches = fake.fetches
        watcher.pause()
        fake.alarm("09:55", fake.calendar("a"))
        assertEquals("Paused until tomorrow", title())
        assertEquals(fetches, fake.fetches)
        val tomorrow = fake.today.plusDays(1)
        fake.alarm("07:01", fake.calendar("a", day = tomorrow), tomorrow)
        assertEquals("Calendar changed, 7:01", title())
    }

    @Test
    fun everythingSurvivesARestart() {
        fake.setUp()
        fake.alarm("09:55", fake.calendar("a"))
        val state = watcher.state
        fake.watcher = fake.create()
        assertEquals(state, watcher.state)
        watcher.restart(showAgain = true)
        assertEquals("Calendar changed, 9:55", title())
        fake.alarm("09:56", fake.calendar("a"))
        assertEquals("no change", Store(app, KeystoreVault()).readLog().last().result)
    }

    @Test
    fun loggingOutForgetsTheLoginAndIgnoresACheckStillRunning() {
        fake.setUp()
        fake.duringFetch = { watcher.logOut() }
        fake.alarm("09:55", fake.calendar("a"))
        assertNull(shown())
        assertNull(nextAlarm())
        assertFalse(fake.create().loggedIn)
        assertNull(watcher.state.lastSuccess)
    }

    @Test
    fun loggingInAgainKeepsTheLastCalendarForTheSameUserOnly() {
        fake.setUp()
        fake.alarm("09:54", rejected)
        fake.outcome = fake.calendar("a")
        assertNull(watcher.logIn("user", "new-password"))
        assertEquals("a change made in between is caught", "Calendar changed, 9:54", title())
        fake.outcome = fake.calendar()
        watcher.logIn("someone-else", "password")
        assertEquals("No new changes", title())
    }

    @Test
    fun theLogKeepsResponsesForFailuresAndAroundEachChange() {
        fake.setUp()
        fake.alarm("09:54", fake.calendar())
        fake.alarm("09:55", failed)
        fake.alarm("09:56", fake.calendar())
        fake.alarm("09:57", fake.calendar("a"))
        fake.alarm("09:58", fake.calendar("a"))
        fake.alarm("09:59", fake.calendar("a"))
        val log = Store(app, KeystoreVault()).readLog()
        val kept = log.associate { it.result to it.exchanges.isNotEmpty() }
        assertEquals(listOf(false, false, true, true, true, false, true), log.map { it.exchanges.isNotEmpty() })
        assertTrue(kept.getValue("failed: timed out") && kept.getValue("changed: 1 shift added"))

        val later = fake.today.plusDays(3)
        fake.alarm("09:00", failed, later)
        val left = Store(app, KeystoreVault()).readLog().map { it.result }
        // The checks behind "Calendar changed" and "Last checked" stay, however old.
        assertEquals(listOf("changed: 1 shift added", "no change", "failed: timed out"), left)
        assertFalse("secret-password" in watcher.log())
    }
}
