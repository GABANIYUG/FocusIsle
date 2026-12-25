package com.yug.focusisle

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.yug.focusisle.data.local.IslandProject
import com.yug.focusisle.data.model.IslandProjectConfig
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FocusIsleFirstLightUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun activationIsReachableOnShortScreen() {
        var starts = 0
        ui.setContent {
            Box(Modifier.size(300.dp, 220.dp).verticalScroll(rememberScrollState())) {
                ProjectEntry(checkNotNull(IslandProjectConfig.find("first_light")),
                    null, setOf("lighthouse"), false, 0, { starts++ }, {})
            }
        }
        ui.onNodeWithText("Start First Light").performScrollTo().assertIsDisplayed().performClick()
        ui.runOnIdle { assertEquals(1, starts) }
    }

    @Test fun ferryHasItsOwnAccessibleTarget() {
        ui.setContent { PostcardButton(1_000L, Modifier) }
        ui.onNodeWithContentDescription("First ferry").assertHasClickAction().performClick()
        ui.onNodeWithText("Close").assertIsDisplayed().performClick()
    }

    @Test fun postcardCanBeReopenedWithoutStartingAgain() {
        ui.setContent {
            ProjectEntry(checkNotNull(IslandProjectConfig.find("first_light")),
                IslandProject("first_light", 60, "a", 15, 1_000L),
                setOf("lighthouse"), false, 0, {}, {})
        }
        repeat(2) {
            ui.onNodeWithText("Open ferry postcard").performClick()
            ui.onNodeWithText("The first ferry").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Close").performClick()
        }
        ui.onNodeWithText("Start First Light").assertDoesNotExist()
    }

    @Test fun shortScreenChooserCanStartReadingLights() {
        var chosen = ""
        ui.setContent {
            Box(Modifier.size(300.dp, 210.dp).verticalScroll(rememberScrollState())) {
                ProjectBoard(emptyList(), setOf("library"), false, 0, { chosen = it }, {})
            }
        }
        ui.onNodeWithText("Choose project · Postcards").performScrollTo().performClick()
        ui.onNodeWithText("Start Reading Lights").performScrollTo().assertIsDisplayed().performClick()
        ui.runOnIdle { assertEquals(IslandProjectConfig.READING, chosen) }
    }

    @Test fun pausedTimerPreventsChooserSwitches() {
        ui.setContent {
            ProjectBoard(emptyList(), setOf("garden"), true, 0, {}, {})
        }
        ui.onNodeWithText("Choose project · Postcards").performClick()
        ui.onNodeWithText("Start Butterfly Cove").performScrollTo().assertIsNotEnabled()
    }

    @Test fun allThreeNewPostcardsOpen() {
        val ids = listOf(IslandProjectConfig.GROVE, IslandProjectConfig.COVE, IslandProjectConfig.READING)
        ui.setContent {
            androidx.compose.foundation.layout.Column {
                for (id in ids) PostcardButton(1_000L, id = id)
            }
        }
        for ((label, title) in listOf("grove" to "A little shade", "butterfly" to "A garden with wings",
                "library" to "One more chapter")) {
            ui.onNodeWithText("Open $label postcard").performClick()
            ui.onNodeWithText(title).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Close").performClick()
        }
    }
}
