package io.github.sjbrown.lineupwatch

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.os.ParcelFileDescriptor
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sjbrown.lineupwatch.core.Calendar
import io.github.sjbrown.lineupwatch.core.Outcome
import io.github.sjbrown.lineupwatch.core.Shift
import io.github.sjbrown.lineupwatch.portal.CheckResult
import io.github.sjbrown.lineupwatch.portal.Token
import java.io.OutputStream
import java.time.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Runs the whole chain on real Android, from the alarm to the notification. Only the portal is invented. */
@RunWith(Parameterized::class)
class CheckTest(private val round: Int) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters
        fun rounds() = (1..12).toList()
    }

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as LineupWatchApp
    private val manager = app.getSystemService(NotificationManager::class.java)
    @Volatile private var shifts = emptyList<Shift>()

    private val watcher = Watcher(app, Store(app, KeystoreVault())) { login, day, _, _ ->
        CheckResult(Outcome.Success(Calendar(day, shifts, emptyList())), login.copy(token = Token("token", Instant.MAX)), emptyList())
    }

    @Before
    fun setUp() {
        instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        app.watcher = watcher
        watcher.logOut()
        assertEquals(null, watcher.logIn("user", "secret-password"))
        watcher.finishSetup()
    }

    @After
    fun tearDown() = watcher.logOut()

    private fun shown(): StatusBarNotification? {
        // Android may add a summary of its own for a group.
        val ours = manager.activeNotifications.filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        assertTrue("${ours.size} notifications", ours.size <= 1)
        return ours.singleOrNull()
    }

    private fun title() = shown()?.notification?.extras?.getString(Notification.EXTRA_TITLE).orEmpty()

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 30_000
        while (!condition()) {
            if (System.currentTimeMillis() > end) throw AssertionError("No $what. Showing: ${title()}. On screen: ${textOnScreen()}. State: ${watcher.state}")
            Thread.sleep(100)
        }
    }

    @Test
    fun anAlarmFindsAChangeAndASwipeClearsIt() {
        waitFor("first status") { title() == "No new changes" }
        val now = Instant.now()
        shifts = listOf(Shift("a", now, now.plusSeconds(3600), "Lesson", null, null))
        Alarms(app).set(now.plusSeconds(2))
        waitFor("change") { title().startsWith("Calendar changed") }
        waitFor("end of the service") { shown()!!.notification.flags and Notification.FLAG_FOREGROUND_SERVICE == 0 }
        assertEquals(Notification.VISIBILITY_PUBLIC, shown()!!.notification.visibility)

        shown()!!.notification.deleteIntent.send()
        waitFor("next headline") { title() == "No new changes" }
    }

    @Test
    fun theNotificationCanBeReadOnALockedPhone() {
        shell("locksettings set-pin 1234")
        try {
            val now = Instant.now()
            shifts = listOf(Shift("a", now, now.plusSeconds(3600), "Lesson", null, null))
            shell("input keyevent KEYCODE_SLEEP")
            waitFor("locked phone") { app.getSystemService(KeyguardManager::class.java).isDeviceLocked }
            Alarms(app).set(Instant.now().plusSeconds(2))
            waitFor("change") { title().startsWith("Calendar changed") }
            shell("input keyevent KEYCODE_WAKEUP")
            waitFor("text on the lock screen") { textOnScreen().run { "Calendar changed" in this && "Last checked" in this } }
            val found = listOf("Calendar changed", "Last checked").map { text ->
                instrumentation.uiAutomation.windows.any { it.root?.findAccessibilityNodeInfosByText(text)?.any { node -> node.isVisibleToUser } == true }
            }
            assertEquals("OLD SEARCH, new one sees: ${textOnScreen()}", listOf(true, true), found)
        } finally {
            shell("locksettings clear --old 1234")
            shell("input keyevent KEYCODE_WAKEUP")
            shell("wm dismiss-keyguard")
        }
    }

    private fun shell(command: String) {
        val output = instrumentation.uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.copyTo(OutputStream.nullOutputStream()) }
    }

    private fun textOnScreen(): String {
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        fun texts(node: AccessibilityNodeInfo?): List<String> = when {
            node == null || !node.isVisibleToUser -> emptyList()
            else -> listOfNotNull(node.text?.toString()) + (0 until node.childCount).flatMap { texts(node.getChild(it)) }
        }
        return automation.windows.flatMap { texts(it.root) }.joinToString(" / ")
    }

    @Test
    fun theLoginIsReadBackButNeverStoredAsPlainText() {
        assertEquals("secret-password", Store(app, KeystoreVault()).readLogin()!!.password)
        val files = app.getDatabasePath("x").parentFile!!.listFiles()!!.filter { it.name.startsWith("lineupwatch") }
        assertTrue(files.isNotEmpty())
        for (file in files) assertFalse(file.name, "secret-password" in file.readText(Charsets.ISO_8859_1))
    }
}
