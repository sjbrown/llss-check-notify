package io.github.sjbrown.lineupwatch

import android.content.Intent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class ScreensTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun everyBoxMustBeTickedToContinue() {
        compose.onAllNodes(isToggleable()).assertCountEquals(DISCLAIMER.size)
        for (sentence in DISCLAIMER) {
            compose.onNodeWithText("Continue").assertIsNotEnabled()
            compose.onNodeWithText(sentence).performScrollTo().performClick()
        }
        compose.onNodeWithText(DISCLAIMER.last()).performClick()
        compose.onNodeWithText("Continue").assertIsNotEnabled()
        compose.onNodeWithText(DISCLAIMER.last()).performClick()
        compose.onNodeWithText("Continue").assertIsEnabled().performClick()
        compose.onNodeWithText("Staff portal login").assertIsDisplayed()

        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Staff portal login").assertIsDisplayed()
    }

    @Test
    fun installSignalOpensItsStorePage() {
        compose.onNodeWithText("Install Signal").performClick()
        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("org.thoughtcrime.securesms", intent.data!!.getQueryParameter("id"))
    }
}
