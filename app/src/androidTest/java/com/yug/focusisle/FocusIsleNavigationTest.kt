package com.yug.focusisle

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yug.focusisle.data.local.IslandProject
import com.yug.focusisle.data.model.DailyFocusStats
import com.yug.focusisle.data.model.IslandProjectConfig
import com.yug.focusisle.data.model.WeeklyFocusStats
import com.yug.focusisle.ui.screens.FocusStatisticsScreen
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FocusIsleNavigationTest {
    @get:Rule val ui = createComposeRule()

    @Test fun previousRoutesReopenAndUnknownRoutesRecover() {
        val legacy = mapOf(
            "home" to Screen.MainTab.Home,
            "history" to Screen.MainTab.History,
            "insights" to Screen.MainTab.Insights,
            "shop" to Screen.MainTab.Shop,
            "island_builder" to Screen.IslandBuilder,
            "focus_session" to Screen.FocusSession,
            "focus_timer:45" to Screen.FocusTimer(45),
            "debug_tools" to Screen.DebugTools
        )
        for ((route, target) in legacy) assertEquals(target, ScreenSaver.restore(route))
        assertEquals(Screen.MainTab.Home, ScreenSaver.restore("not-a-screen"))
        assertEquals(Screen.FocusTimer(25), ScreenSaver.restore("focus_timer:bad"))
        assertEquals(Screen.MainTab.Island, parentOf(restoreScreen("shop")))
        assertEquals(Screen.MainTab.Island, parentOf(Screen.IslandBuilder))
    }

    @Test fun focusTabReturnsToTheOpenTimerOrStartsSetup() {
        var duration: Int? = 45
        var destination: Screen = Screen.MainTab.Home
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                IsleNavigation(Screen.MainTab.Home, { destination = focusDestination(duration) }, {}, {}, {})
            }
        }
        val focus = hasText("Focus") or hasContentDescription("Focus")
        ui.onNode(focus).performClick()
        ui.runOnIdle {
            assertEquals(Screen.FocusTimer(45), destination)
            duration = null
        }
        ui.onNode(focus).performClick()
        ui.runOnIdle { assertEquals(Screen.FocusSession, destination) }
    }

    @Test fun selectedJournalPageSurvivesSavedStateRestoration() {
        val restoration = StateRestorationTester(ui)
        restoration.setContent {
            var page by rememberSaveable(stateSaver = ScreenSaver) {
                mutableStateOf<Screen>(Screen.MainTab.Insights)
            }
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                JournalPage(page as Screen.MainTab, { page = it }, {}) { Text("Page ${page.route()}") }
            }
        }
        val choice = ui.onAllNodesWithText("Postcards")
        if (choice.fetchSemanticsNodes().isEmpty()) ui.onNodeWithText("Week  ▾").performClick()
        ui.onNodeWithText("Postcards").performClick()
        restoration.emulateSavedInstanceStateRestore()
        ui.onNodeWithText("Page postcards").assertIsDisplayed()
    }

    @Test fun earnedPostcardCanReopenAndUnfinishedProjectsStayLocked() {
        val earned = IslandProject(IslandProjectConfig.COVE, 45, "done", 15, 1000L)
        ui.setContent { PostcardShelf(listOf(earned)) {} }
        ui.onNodeWithText("Open butterfly postcard").performScrollTo().performClick()
        ui.onNodeWithText("A garden with wings").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Close").performClick()
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        ui.onNodeWithText("Starter Grove").assertIsDisplayed()
        ui.onNodeWithText("Open grove postcard").assertDoesNotExist()
    }

    @Test fun largeTextShowsSelectedDayWithoutAnotherSwipe() {
        val first = LocalDate.of(2026, 12, 18)
        val days = List(7) { i ->
            if (i == 2) DailyFocusStats(first.plusDays(2), 45, 1, 9)
            else DailyFocusStats(first.plusDays(i.toLong()))
        }
        val week = WeeklyFocusStats(days, 45, 1, 9, days.last())
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                Box(Modifier.size(320.dp, 400.dp)) {
                    FocusStatisticsScreen(days.last(), week, {}, {})
                }
            }
        }
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        val day = days[2].date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        ui.onNodeWithText(day).performScrollTo().performClick()
        ui.waitForIdle()
        ui.onNodeWithText("45 min  ·  1 session  ·  +9 Sunlight").assertIsDisplayed()
    }

    @Test fun privacyExplainsBackupAndStorageOnShortScreens() {
        ui.setContent {
            Column(Modifier.size(275.dp, 215.dp).verticalScroll(rememberScrollState())) {
                PrivacyPanel()
            }
        }
        ui.onNodeWithText("Privacy & data").performClick()
        ui.onNodeWithText("Backup and transfer").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Open Android app info").performScrollTo().assertIsDisplayed()
    }
}
