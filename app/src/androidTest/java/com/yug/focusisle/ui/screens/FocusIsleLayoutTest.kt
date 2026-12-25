package com.yug.focusisle.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yug.focusisle.FocusHistoryScreen
import com.yug.focusisle.FocusSessionScreen
import com.yug.focusisle.data.local.FocusSession
import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.data.model.DailyFocusStats
import com.yug.focusisle.data.model.WeeklyFocusStats
import com.yug.focusisle.ui.theme.FocusIsleTheme
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

// Component tests use in-memory values and never buy items or start real timers.
class FocusIsleLayoutTest {
    @get:Rule val ui = createComposeRule()

    private fun compact(content: @Composable () -> Unit) {
        ui.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.35f)) {
                FocusIsleTheme(darkTheme = false, dynamicColor = false) {
                    Box(Modifier.size(320.dp, 430.dp)) { content() }
                }
            }
        }
    }

    @Test fun inventoryAndSaveAreReachableOnAShortScreen() {
        val saved = mutableListOf<String>()
        compact {
            IslandBuilderScreen(
                placedObjects = listOf(OwnedIslandObject("home", "cottage", 0L, 0, 0)),
                inventoryObjects = listOf(OwnedIslandObject("new", "tree", 0L)),
                onPlaceObject = { id, x, y, done ->
                    saved.add("$id/$x/$y")
                    done(true)
                },
                onReturnToInventory = { _, done -> done(false) },
                onBack = {}
            )
        }
        ui.onNodeWithText("Palm Tree").performScrollTo().assertIsDisplayed().performClick()
        ui.onNodeWithText("Place here").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithText("Next free spot").performScrollTo().performClick()
        ui.onNodeWithText("Place here").performScrollTo().assertIsEnabled().performClick()
        ui.runOnIdle { assertEquals(listOf("new/2/0"), saved) }
    }

    @Test fun durationPickerKeepsTheActionVisible() {
        var chosen = 0
        var intention: String? = null
        compact {
            FocusSessionScreen(onBack = {}, onStartTimer = { minutes, tag ->
                chosen = minutes
                intention = tag
            })
        }
        ui.onNodeWithText("Study").performScrollTo().performClick()
        ui.onNodeWithText("Begin Focus").assertIsDisplayed()
        ui.onNodeWithText("45 min").performScrollTo().performClick()
        ui.onNodeWithText("Daily goal and alerts").performScrollTo().performClick()
        ui.onNodeWithText("Exact alarms", substring = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithText("Begin Focus").assertIsDisplayed().performClick()
        ui.runOnIdle {
            assertEquals(45, chosen)
            assertEquals("Study", intention)
        }
    }

    @Test fun tallestDayCanBeSelectedForDetails() {
        val first = LocalDate.of(2026,12,18)
        val days = (0..6).map { d ->
            if (d == 3) DailyFocusStats(first.plusDays(3), 75, 2, 15)
            else DailyFocusStats(first.plusDays(d.toLong()))
        }
        val week = WeeklyFocusStats(days, 75, 2, 15, days.last())
        compact { FocusStatisticsScreen(days.last(), week, {}, {}) }
        val label = days[3].date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        ui.onNodeWithText(label).performScrollTo().assertIsDisplayed().performClick()
        ui.onNodeWithText("75 min  ·  2 sessions  ·  +15 Sunlight")
            .performScrollTo().assertIsDisplayed()
    }

    @Test fun lastShopCardAndFocusActionAreReachable() {
        compact {
            IslandShopScreen(
                sunlight = 40, ownedObjects = emptyList(),
                onBuyItem = { _, done -> done(false) }, onBack = {}, onStartFocus = {}
            )
        }
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(5)
        ui.onNodeWithText("Guide Lighthouse").performScrollTo().assertIsDisplayed()
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(6)
        ui.onNodeWithText("Focus to earn Sunlight").performScrollTo().assertIsDisplayed()
    }

    @Test fun lastHistoryCardCanScrollIntoView() {
        val rows = List(12) {
            FocusSession(id = it.toLong() + 1L, sessionId = "row$it",
                durationMinutes = if (it == 11) 60 else 25,
                sunlightEarned = if (it == 11) 12 else 5, completedAt = 1000L)
        }
        compact { FocusHistoryScreen(rows, {}, {}) }
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(13)
        ui.onNodeWithText("60 min of focus").assertIsDisplayed()
        ui.onNodeWithText("☀ +12").assertIsDisplayed()
    }
}
