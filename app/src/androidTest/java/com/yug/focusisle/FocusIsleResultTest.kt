package com.yug.focusisle

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.yug.focusisle.data.local.FocusSession
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FocusIsleResultTest {
    @get:Rule val ui = createComposeRule()

    @Test fun breakCanBeSkippedWithoutSubmittingAnAnswer() {
        var home = 0
        var answers = 0
        ui.setContent {
            Box(Modifier.size(320.dp, 430.dp)) {
                SessionResult(
                    FocusSession(sessionId = "one", durationMinutes = 25, sunlightEarned = 5,
                        completedAt = 100L, intention = "Read"),
                    onReflection = { answers++ }, onHome = { home++ }
                )
            }
        }
        ui.onNodeWithText("+5 Sunlight").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Take a 5-minute break").performScrollTo().performClick()
        ui.onNodeWithText("Skip break").performScrollTo().performClick()
        ui.runOnIdle {
            assertEquals(1, home)
            assertEquals(0, answers)
        }
    }
}
