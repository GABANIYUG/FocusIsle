package com.yug.focusisle

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.data.local.FocusIsleDao
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.local.FocusSession
import com.yug.focusisle.data.local.PlayerProfile
import com.yug.focusisle.data.repository.FocusIsleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class FocusIsleDatabaseTest {

    private lateinit var database: FocusIsleDatabase
    private lateinit var dao: FocusIsleDao
    private lateinit var repository: FocusIsleRepository

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(
            context,
            FocusIsleDatabase::class.java
        ).allowMainThreadQueries().build()

        dao = database.focusIsleDao()
        repository = FocusIsleRepository(dao)
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        database.close()
    }

    // Test A: Submit one 25-minute session once.
    @Test
    fun testA_submitOneSession_awardsSunlightAndMinutes() = runBlocking {
        val sessionId = "session-uuid-1"
        val isRecorded = repository.completeFocusSession(durationMinutes = 25, sessionId = sessionId)

        assertTrue(isRecorded)

        val sessions = dao.observeAllFocusSessions().first()
        assertEquals(1, sessions.size)
        assertEquals(25, sessions[0].durationMinutes)
        assertEquals(5, sessions[0].sunlightEarned)
        assertEquals(sessionId, sessions[0].sessionId)

        val profile = dao.observePlayerProfile().first()
        assertEquals(5, profile?.sunlight)
        assertEquals(25, profile?.totalFocusMinutes)
    }

    // Test B: Submit the same session identifier a second time.
    @Test
    fun testB_submitDuplicateSession_ignoresDuplicateAndDoesNotAwardExtraSunlight() = runBlocking {
        val sessionId = "session-uuid-duplicate"

        // First submission
        val firstResult = repository.completeFocusSession(durationMinutes = 25, sessionId = sessionId)
        assertTrue(firstResult)

        // Duplicate submission with same sessionId
        val secondResult = repository.completeFocusSession(durationMinutes = 25, sessionId = sessionId)
        assertFalse(secondResult)

        // Verify database state remains exactly 1 session record and 5 Sunlight
        val sessions = dao.observeAllFocusSessions().first()
        assertEquals(1, sessions.size)

        val profile = dao.observePlayerProfile().first()
        assertEquals(5, profile?.sunlight)
        assertEquals(25, profile?.totalFocusMinutes)
    }

    // Test C: Submit a different session identifier with the same duration.
    @Test
    fun testC_submitDifferentSession_addsSecondRecordAndAwardsMoreSunlight() = runBlocking {
        val session1 = "session-uuid-alpha"
        val session2 = "session-uuid-beta"

        repository.completeFocusSession(durationMinutes = 25, sessionId = session1)
        repository.completeFocusSession(durationMinutes = 25, sessionId = session2)

        val sessions = dao.observeAllFocusSessions().first()
        assertEquals(2, sessions.size)

        val profile = dao.observePlayerProfile().first()
        assertEquals(10, profile?.sunlight)
        assertEquals(50, profile?.totalFocusMinutes)
    }

    // Test D: Verify that duplicate submission cannot leave player profile partially updated.
    @Test
    fun testD_duplicateSubmission_transactionIsAtomicAndDoesNotModifyProfile() = runBlocking {
        // Prepare initial state
        dao.insertDefaultProfile(PlayerProfile(id = 1, sunlight = 10, totalFocusMinutes = 50))
        val initialProfile = dao.observePlayerProfile().first()
        assertEquals(10, initialProfile?.sunlight)

        val session = FocusSession(
            sessionId = "unique-session-id",
            durationMinutes = 15,
            sunlightEarned = 3,
            completedAt = System.currentTimeMillis()
        )

        // First transaction succeeds
        val success1 = dao.recordCompletedSession(session)
        assertTrue(success1)

        val profileAfterFirst = dao.observePlayerProfile().first()
        assertEquals(13, profileAfterFirst?.sunlight)
        assertEquals(65, profileAfterFirst?.totalFocusMinutes)

        // Second transaction with same session ID must fail insertion and return false, leaving profile unchanged
        val success2 = dao.recordCompletedSession(session)
        assertFalse(success2)

        val profileAfterSecond = dao.observePlayerProfile().first()
        assertEquals(13, profileAfterSecond?.sunlight)
        assertEquals(65, profileAfterSecond?.totalFocusMinutes)
    }

    // Test E: Verify actual dao.recordCompletedSession transaction rollback using an SQLite BEFORE UPDATE trigger
    @Test
    fun testE_actualDaoTransactionRollback_onUpdateFailure_rollsBackSessionAndPreservesProfile() = runBlocking {
        // 1. Prepare existing player profile with known Sunlight and focus-minute values
        dao.insertDefaultProfile(PlayerProfile(id = 1, sunlight = 10, totalFocusMinutes = 50))

        // 2. Create SQLite BEFORE UPDATE trigger on player_profile that raises an ABORT exception
        database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER test_abort_trigger BEFORE UPDATE ON player_profile BEGIN SELECT RAISE(ABORT, 'Simulated update failure'); END;"
        )

        val session = FocusSession(
            sessionId = "trigger-rollback-session-id",
            durationMinutes = 25,
            sunlightEarned = 5,
            completedAt = System.currentTimeMillis()
        )

        var exceptionThrown = false
        try {
            // 3 & 4. Call actual dao.recordCompletedSession.
            // insertFocusSession succeeds inside the transaction, then updatePlayerProgress fails due to the trigger.
            dao.recordCompletedSession(session)
        } catch (_: Exception) {
            // 5. Catch expected database exception
            exceptionThrown = true
        } finally {
            // 8. Remove the temporary trigger after the test
            database.openHelper.writableDatabase.execSQL("DROP TRIGGER IF EXISTS test_abort_trigger")
        }

        assertTrue(exceptionThrown)

        // 6. Verify that focus_sessions insertion was completely rolled back
        val sessions = dao.observeAllFocusSessions().first()
        assertEquals(0, sessions.size)

        // 7. Verify that existing player profile retains original Sunlight and focus minutes
        val profile = dao.observePlayerProfile().first()
        assertEquals(10, profile?.sunlight)
        assertEquals(50, profile?.totalFocusMinutes)
    }
}
