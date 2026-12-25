package com.yug.focusisle

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test

// Runs the real Activity. The app can expose a semantics tree even when the display is black.
class FocusIsleLaunchTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun homeDrawsAndJournalSurvivesRecreation() {
        ui.onNodeWithText("FocusIsle").assertIsDisplayed()
        assertFrame()
        ui.onNode(hasText("Journal") or hasContentDescription("Journal")).performClick()
        ui.onNodeWithText("Your week").assertIsDisplayed()
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Your week").assertIsDisplayed()
        assertFrame()
        ui.onNode(hasText("Home") or hasContentDescription("Home")).performClick()
        ui.onNodeWithText("FocusIsle").assertIsDisplayed()
    }

    private fun assertFrame() {
        ui.waitForIdle()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        var last = "no screenshot"
        repeat(4) {
            val raw = automation.takeScreenshot()
            if (raw != null) {
                val bmp = if (raw.config == Bitmap.Config.HARDWARE)
                    checkNotNull(raw.copy(Bitmap.Config.ARGB_8888, false)) else raw
                try {
                    var min = 255
                    var max = 0
                    var lit = 0
                    var count = 0
                    for (y in 12 until 88) for (x in 6 until 94) {
                        val pixel = bmp.getPixel(x * bmp.width / 100, y * bmp.height / 100)
                        val level = (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3
                        min = minOf(min, level)
                        max = maxOf(max, level)
                        count++
                        if (level > 20) lit++
                    }
                    if (lit > count / 10 && max - min >= 20) return
                    last = "lit $lit of $count samples, range $min to $max"
                } finally {
                    if (bmp !== raw) bmp.recycle()
                    raw.recycle()
                }
            }
            android.os.SystemClock.sleep(350)
        }
        fail("No visible FocusIsle frame ($last). Check screen lock, window focus and graphics.")
    }
}
