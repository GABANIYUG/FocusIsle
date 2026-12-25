package com.yug.focusisle

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FocusIsleAccessTest {
    @get:Rule val ui = createComposeRule()

    @Test fun timerDescribesRoundedTimeAndNeverGoesNegative() {
        var time by mutableLongStateOf(60_001L)
        ui.setContent { ClockFace(time, "In focus") }
        ui.onNodeWithContentDescription("1 minute 1 second remaining").assertIsDisplayed()
        ui.runOnIdle { time = 60_000L }
        ui.onNodeWithContentDescription("1 minute remaining").assertIsDisplayed()
        ui.runOnIdle { time = -1L }
        ui.onNodeWithContentDescription("0 seconds remaining").assertIsDisplayed()
    }

    @Test fun compactNavigationHasNamedTouchTargetsAndOpensEachDestination() {
        val visits = mutableListOf<String>()
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.8f)) {
                Box(Modifier.size(290.dp, 160.dp)) {
                    IsleNavigation(Screen.MainTab.Home,
                        onFocus = { visits.add("Focus") }, onHome = { visits.add("Home") },
                        onIsland = { visits.add("Island") }, onJournal = { visits.add("Journal") })
                }
            }
        }
        val labels = listOf("Home", "Focus", "Island", "Journal")
        for (label in labels) {
            ui.onNodeWithContentDescription(label).assertHasClickAction()
                .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        }
        ui.runOnIdle { assertEquals(labels, visits) }
    }

    @Test fun reducedMotionHasOneSwitchAndRespectsSystemOverride() {
        var reduced by mutableStateOf(false)
        var allowed by mutableStateOf(true)
        ui.setContent {
            val prefs = IslandMotion(reduced, allowed, true) { reduced = it }
            CompositionLocalProvider(LocalIslandMotion provides prefs) {
                Column { MotionSetting() }
            }
        }
        ui.onNode(isToggleable()).assertIsOff().performClick()
        ui.onNode(isToggleable()).assertIsOn()
        ui.onNodeWithText("Island sparkles stay still.", substring = true).assertIsDisplayed()
        ui.runOnIdle { allowed = false }
        ui.onNode(isToggleable()).performClick()
        ui.onNodeWithText("Animations are off in Android settings.").assertIsDisplayed()
    }
}
