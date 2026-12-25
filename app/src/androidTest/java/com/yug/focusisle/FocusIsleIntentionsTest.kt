package com.yug.focusisle

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.model.FocusOptions
import com.yug.focusisle.data.repository.FocusIsleRepository
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusIsleIntentionsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun withRepo(block: suspend (FocusIsleRepository) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(context, FocusIsleDatabase::class.java).build()
        try {
            runBlocking { block(FocusIsleRepository(db.focusIsleDao())) }
        } finally {
            db.close()
        }
    }

    @Test fun taggedSessionSurvivesPauseResumeAndReceiverStyleCompletion() = withRepo { repo ->
        assertTrue(repo.startActiveFocusSession("study", 25, 1_500_000L, 1_500_000L, 2, "Study"))
        assertTrue(repo.pauseActiveFocusSession("study", 600_000L))
        assertEquals("Study", repo.getActiveFocusSession()?.intention)
        assertTrue(repo.resumeActiveFocusSession("study", 2_000_000L))
        assertFalse(repo.completeActiveSessionSafely(25, "study", 2, 1_999_999L))
        assertTrue(repo.completeActiveSessionSafely(25, "study", 2, 2_000_000L))
        assertFalse(repo.completeActiveSessionSafely(25, "study", 2, 2_000_001L))
        assertEquals("Study", repo.completedSessionById("study")?.intention)
        assertEquals(5, repo.observePlayerProfile().first()?.sunlight)
    }

    @Test fun blockedStartKeepsLastDurationAndActiveTag() = withRepo { repo ->
        assertTrue(repo.startActiveFocusSession("a", 45, 2_700_000L, 2_700_000L, 1, "Read"))
        assertFalse(repo.startActiveFocusSession("b", 60, 3_600_000L, 3_600_000L, 1, "Other"))
        assertEquals(45, repo.observePlayerProfile().first()?.lastFocusMinutes)
        assertEquals("Read", repo.getActiveFocusSession()?.intention)
        assertTrue(repo.resetActiveFocusSession("a"))
        assertTrue(repo.observeAllFocusSessions().first().isEmpty())
    }

    @Test fun reflectionAndSkipNeverChangeReward() = withRepo { repo ->
        assertTrue(repo.startActiveFocusSession("q", 15, 900_000L, 900_000L, 8))
        assertTrue(repo.completeActiveSessionSafely(15, "q", 8, 900_000L))
        val original = repo.observePlayerProfile().first()
        assertNull(repo.completedSessionById("q")?.intention)
        assertTrue(repo.saveReflection("q", "Yes"))
        assertEquals("Yes", repo.completedSessionById("q")?.reflection)
        assertTrue(repo.saveReflection("q", "Partly"))
        assertTrue(repo.saveReflection("q", null))
        assertNull(repo.completedSessionById("q")?.reflection)
        assertFalse(repo.saveReflection("unknown", "Yes"))
        assertEquals(original, repo.observePlayerProfile().first())
        assertEquals(1, repo.observeAllFocusSessions().first().size)
    }

    @Test fun goalCanBeDisabledAndDoesNotCapEarnings() = withRepo { repo ->
        repo.setDailyGoal(30)
        assertTrue(repo.startActiveFocusSession("w", 60, 3_600_000L, 3_600_000L, 3, "Work"))
        assertTrue(repo.completeActiveSessionSafely(60, "w", 3, 3_600_000L))
        val profile = checkNotNull(repo.observePlayerProfile().first())
        assertEquals(30, profile.dailyGoalMinutes)
        assertEquals(12, profile.sunlight)
        assertEquals(60, profile.totalFocusMinutes)
        repo.setDailyGoal(0)
        assertEquals(profile.copy(dailyGoalMinutes = 0), repo.observePlayerProfile().first())
    }

    @Test fun restClockStopsAtZero() {
        assertEquals(300_000L, FocusOptions.breakRemaining(310_000L, 10_000L))
        assertEquals(100L, FocusOptions.breakRemaining(310_000L, 309_900L))
        assertEquals(0L, FocusOptions.breakRemaining(310_000L, 410_000L))
    }

    @Test fun versionSixUpgradeKeepsProgressAndPausedSession() {
        val name = "migration-${UUID.randomUUID()}.db"
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                old.execSQL("CREATE TABLE player_profile (id INTEGER NOT NULL PRIMARY KEY, sunlight INTEGER NOT NULL, totalFocusMinutes INTEGER NOT NULL, islandLevel INTEGER NOT NULL, lastAcknowledgedLevel INTEGER NOT NULL DEFAULT 1)")
                old.execSQL("CREATE TABLE focus_sessions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sessionId TEXT NOT NULL, durationMinutes INTEGER NOT NULL, sunlightEarned INTEGER NOT NULL, completedAt INTEGER NOT NULL)")
                old.execSQL("CREATE UNIQUE INDEX index_focus_sessions_sessionId ON focus_sessions(sessionId)")
                old.execSQL("CREATE INDEX index_focus_sessions_completedAt ON focus_sessions(completedAt)")
                old.execSQL("CREATE TABLE active_focus_sessions (id INTEGER NOT NULL PRIMARY KEY, sessionId TEXT NOT NULL, durationMinutes INTEGER NOT NULL, status TEXT NOT NULL, deadlineElapsedRealtime INTEGER, remainingMillis INTEGER NOT NULL, bootCount INTEGER NOT NULL, createdAtEpochMillis INTEGER NOT NULL)")
                old.execSQL("CREATE TABLE owned_island_objects (instanceId TEXT NOT NULL PRIMARY KEY, itemId TEXT NOT NULL, purchasedAt INTEGER NOT NULL, gridX INTEGER, gridY INTEGER)")
                old.execSQL("INSERT INTO player_profile VALUES (1,45,1500,5,5)")
                old.execSQL("INSERT INTO focus_sessions VALUES (1,'history',25,5,100)")
                old.execSQL("INSERT INTO active_focus_sessions VALUES (1,'active',45,'PAUSED',NULL,30000,7,100)")
                old.execSQL("INSERT INTO owned_island_objects VALUES ('tree1','tree',100,3,4)")
                old.version = 6
            }
            val db = Room.databaseBuilder(context, FocusIsleDatabase::class.java, name)
                .addMigrations(FocusIsleDatabase.MIGRATION_6_7, FocusIsleDatabase.MIGRATION_7_8,
                    FocusIsleDatabase.MIGRATION_8_9).build()
            try {
                runBlocking {
                    val dao = db.focusIsleDao()
                    val profile = checkNotNull(dao.getPlayerProfileSnapshot())
                    assertEquals(45, profile.sunlight)
                    assertEquals(1500, profile.totalFocusMinutes)
                    assertEquals(5, profile.lastAcknowledgedLevel)
                    assertEquals(60, profile.dailyGoalMinutes)
                    assertEquals(45, profile.lastFocusMinutes)
                    val old = checkNotNull(dao.completedSessionById("history"))
                    assertNull(old.intention)
                    assertNull(old.reflection)
                    assertEquals("PAUSED", dao.getActiveFocusSession()?.status)
                    assertEquals(3, dao.getOwnedIslandObjectsSnapshot().single().gridX)
                    assertNull(dao.getProject("first_light"))
                }
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
