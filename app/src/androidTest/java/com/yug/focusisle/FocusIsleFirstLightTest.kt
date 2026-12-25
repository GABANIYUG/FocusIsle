package com.yug.focusisle

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.data.local.PlayerProfile
import com.yug.focusisle.data.repository.FocusIsleRepository
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusIsleFirstLightTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "first-light-${UUID.randomUUID()}.db"
    private lateinit var db: FocusIsleDatabase
    private lateinit var repo: FocusIsleRepository
    private val dao get() = db.focusIsleDao()

    @Before fun open() {
        db = Room.databaseBuilder(context, FocusIsleDatabase::class.java, name).build()
        repo = FocusIsleRepository(dao)
    }

    @After fun clean() {
        db.close()
        context.deleteDatabase(name)
    }

    private suspend fun own() {
        dao.insertOwnedObject(OwnedIslandObject("tower", "lighthouse", 1L))
    }

    private suspend fun begin() {
        own()
        assertTrue(repo.startFirstLight())
    }

    private suspend fun project() = checkNotNull(repo.observeFirstLight().first())

    @Test fun ownershipIsRequiredAndActivationIsFree() = runBlocking {
        dao.insertDefaultProfile(PlayerProfile(sunlight = 120))
        assertFalse(repo.startFirstLight())
        assertTrue(repo.buyIslandItem("lighthouse"))
        assertTrue(repo.startFirstLight())
        assertFalse(repo.startFirstLight())
        assertEquals(0, project().minutes)
        assertEquals(0, dao.getPlayerProfileSnapshot()?.sunlight)
    }

    @Test fun historicalAndDuplicateSessionsDoNotCount() = runBlocking {
        assertTrue(repo.completeFocusSession(60, "before"))
        begin()
        assertEquals(0, project().minutes)
        assertTrue(repo.completeFocusSession(15, "one"))
        assertTrue(repo.completeFocusSession(25, "two"))
        assertFalse(repo.completeFocusSession(15, "one"))
        assertFalse(repo.completeFocusSession(60, "before"))
        assertEquals(40, project().minutes)
        assertNull(project().completedAt)
    }

    @Test fun activeOrPausedTimerBlocksActivation() = runBlocking {
        own()
        assertTrue(repo.startActiveFocusSession("a", 25, 1_500_000L, 1_500_000L, 1))
        assertFalse(repo.startFirstLight())
        assertTrue(repo.pauseActiveFocusSession("a", 300_000L))
        assertFalse(repo.startFirstLight())
        assertTrue(repo.resetActiveFocusSession("a"))
        assertTrue(repo.startFirstLight())
        assertEquals(0, project().minutes)
    }

    @Test fun pausedEarlyAndAbandonedSessionsNeverPowerTheLight() = runBlocking {
        begin()
        assertTrue(repo.startActiveFocusSession("a", 25, 1_500_000L, 1_500_000L, 1))
        assertFalse(repo.completeActiveSessionSafely(25, "a", 1, 1_499_999L))
        assertTrue(repo.pauseActiveFocusSession("a", 1000L))
        assertFalse(repo.completeActiveSessionSafely(25, "a", 1, 1_510_000L))
        assertTrue(repo.resetActiveFocusSession("a"))
        assertFalse(repo.completeActiveSessionSafely(25, "a", 1, 1_520_000L))
        assertEquals(0, project().minutes)
        assertTrue(repo.observeAllFocusSessions().first().isEmpty())
    }

    @Test fun foregroundAndReceiverRaceAtThirtyFiveMinutes() = runBlocking {
        begin()
        assertTrue(repo.completeFocusSession(35, "prior"))
        assertEquals(35, project().minutes)
        assertTrue(repo.startActiveFocusSession("final", 25, 1_500_000L, 1_500_000L, 7, "Study"))
        val results = List(2) {
            async(Dispatchers.IO) { repo.completeActiveSessionSafely(25, "final", 7, 1_500_000L) }
        }.awaitAll()
        assertEquals(1, results.count { it })
        val card = project()
        assertEquals(60, card.minutes)
        assertEquals(25, card.lastCredit)
        assertEquals("final", card.lastSessionId)
        assertNotNull(card.completedAt)
        assertEquals(repo.completedSessionById("final")?.completedAt, card.completedAt)
        assertEquals(5, repo.completedSessionById("final")?.sunlightEarned)
        assertEquals("Study", repo.completedSessionById("final")?.intention)
        assertEquals(12, dao.getPlayerProfileSnapshot()?.sunlight)
        assertNull(dao.getActiveFocusSession())
    }

    @Test fun excessMinutesStillEarnFullRewardsAndPostcardStaysFixed() = runBlocking {
        begin()
        assertTrue(repo.completeFocusSession(45, "one"))
        assertTrue(repo.completeFocusSession(25, "two"))
        val card = project()
        assertEquals(60, card.minutes)
        assertEquals(15, card.lastCredit)
        assertEquals(70, dao.getPlayerProfileSnapshot()?.totalFocusMinutes)
        assertEquals(14, dao.getPlayerProfileSnapshot()?.sunlight)
        assertTrue(repo.completeFocusSession(60, "three"))
        assertEquals(card, project())
        assertEquals(26, dao.getPlayerProfileSnapshot()?.sunlight)
        assertFalse(repo.startFirstLight())
    }

    @Test fun movesInventoryAndReopenPreserveTheFerry() = runBlocking {
        begin()
        assertTrue(repo.placeObject("tower", 1, 1))
        assertTrue(repo.completeFocusSession(45, "one"))
        assertTrue(repo.placeObject("tower", 5, 5))
        assertTrue(repo.returnToInventory("tower"))
        db.close()
        open()
        assertEquals(45, project().minutes)
        assertTrue(repo.completeFocusSession(15, "two"))
        val card = project()
        assertNotNull(card.completedAt)
        db.close()
        open()
        assertTrue(repo.placeObject("tower", 0, 0))
        assertEquals(card, project())
    }

    @Test fun failedProjectWriteRollsBackHistoryRewardAndTimerRemoval() = runBlocking {
        begin()
        assertTrue(repo.startActiveFocusSession("a", 60, 3_600_000L, 3_600_000L, 1))
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER refuse_project BEFORE UPDATE ON island_projects " +
                "BEGIN SELECT RAISE(ABORT, 'forced failure'); END"
        )
        val failure = runCatching { repo.completeActiveSessionSafely(60, "a", 1, 3_600_000L) }
        assertTrue(failure.isFailure)
        assertNull(repo.completedSessionById("a"))
        assertEquals(0, dao.getPlayerProfileSnapshot()?.sunlight)
        assertEquals("a", dao.getActiveFocusSession()?.sessionId)
        assertEquals(0, project().minutes)
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER refuse_project")
        assertTrue(repo.completeActiveSessionSafely(60, "a", 1, 3_600_000L))
        assertNotNull(project().completedAt)
    }
}
