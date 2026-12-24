package com.yug.focusisle

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.data.local.FocusIsleDao
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.repository.FocusIsleRepository
import com.yug.focusisle.ui.viewmodel.FocusIsleViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FocusIsleTimerTest {

    private lateinit var database: FocusIsleDatabase
    private lateinit var dao: FocusIsleDao
    private lateinit var repository: FocusIsleRepository

    private val models = mutableListOf<FocusIsleViewModel>()
    private var mockTime = 1000L
    private var mockBootCount = 5

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(
            context,
            FocusIsleDatabase::class.java
        ).allowMainThreadQueries().build()

        dao = database.focusIsleDao()
        repository = FocusIsleRepository(dao)
        mockTime = 1000L
        mockBootCount = 5
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        runBlocking {
            for (model in models) {
                model.viewModelScope.coroutineContext[Job]?.cancelAndJoin()
            }
        }
        database.close()
    }

    @Test
    fun test1_startSession_persistsUniqueIdAndDuration() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        val started = repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = mockTime + 25 * 60_000L,
            remainingMillis = 25 * 60_000L,
            bootCount = mockBootCount
        )

        assertTrue(started)
        val active = dao.getActiveFocusSession()
        assertNotNull(active)
        assertEquals(25, active?.durationMinutes)
        assertEquals(sessionId, active?.sessionId)
        assertEquals("RUNNING", active?.status)
        assertEquals(5, active?.bootCount)
    }

    @Test
    fun test2_secondActiveSession_cannotBeStarted() = runBlocking {
        val sessionId1 = UUID.randomUUID().toString()
        val sessionId2 = UUID.randomUUID().toString()

        val started1 = repository.startActiveFocusSession(
            sessionId = sessionId1,
            durationMinutes = 15,
            deadlineElapsedRealtime = mockTime + 15 * 60_000L,
            remainingMillis = 15 * 60_000L,
            bootCount = mockBootCount
        )
        assertTrue(started1)

        val started2 = repository.startActiveFocusSession(
            sessionId = sessionId2,
            durationMinutes = 25,
            deadlineElapsedRealtime = mockTime + 25 * 60_000L,
            remainingMillis = 25 * 60_000L,
            bootCount = mockBootCount
        )
        assertFalse(started2)

        val active = dao.getActiveFocusSession()
        assertEquals(sessionId1, active?.sessionId)
        assertEquals(15, active?.durationMinutes)
    }

    @Test
    fun test3_pauseSession_storesRemainingTime() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 10,
            deadlineElapsedRealtime = mockTime + 600_000L,
            remainingMillis = 600_000L,
            bootCount = mockBootCount
        )

        mockTime += 50_000L
        val current = dao.getActiveFocusSession()!!
        val remaining = current.deadlineElapsedRealtime!! - mockTime
        repository.pauseActiveFocusSession(remaining)

        val active = dao.getActiveFocusSession()
        assertEquals("PAUSED", active?.status)
        assertEquals(550_000L, active?.remainingMillis)
        assertNull(active?.deadlineElapsedRealtime)
    }

    @Test
    fun test4_resumeSession_calculatesNewDeadline() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 10,
            deadlineElapsedRealtime = mockTime + 600_000L,
            remainingMillis = 600_000L,
            bootCount = mockBootCount
        )

        mockTime += 30_000L
        repository.pauseActiveFocusSession(570_000L)

        mockTime += 100_000L
        val current = dao.getActiveFocusSession()!!
        val newDeadline = mockTime + current.remainingMillis
        repository.resumeActiveFocusSession(newDeadline)

        val active = dao.getActiveFocusSession()
        assertEquals("RUNNING", active?.status)
        assertEquals(mockTime + 570_000L, active?.deadlineElapsedRealtime)
    }

    @Test
    fun test5_resetSession_removesActiveSessionWithoutReward() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 20,
            deadlineElapsedRealtime = mockTime + 1_200_000L,
            remainingMillis = 1_200_000L,
            bootCount = mockBootCount
        )
        assertNotNull(dao.getActiveFocusSession())

        repository.resetActiveFocusSession()
        assertNull(dao.getActiveFocusSession())

        val sessions = dao.observeAllFocusSessions().first()
        assertTrue(sessions.isEmpty())
        val profile = dao.observePlayerProfile().first()
        assertEquals(0, profile?.sunlight ?: 0)
    }

    @Test
    fun test6_recreatingViewModel_restoresActiveSession() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = mockTime + 1_500_000L,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )
        val session1 = dao.getActiveFocusSession()
        assertNotNull(session1)

        val viewModel = FocusIsleViewModel(
            repository,
            timeProvider = { mockTime },
            bootCountProvider = { mockBootCount }
        ).also { models.add(it) }
        viewModel.recoverActiveSession()

        val session2 = dao.getActiveFocusSession()
        assertNotNull(session2)
        assertEquals(session1?.sessionId, session2?.sessionId)
        assertEquals(25, session2?.durationMinutes)
    }

    @Test
    fun test7_processDeathSimulation_restoresRemainingTime() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 10,
            deadlineElapsedRealtime = mockTime + 600_000L,
            remainingMillis = 600_000L,
            bootCount = mockBootCount
        )

        mockTime += 120_000L // 2 minutes pass

        val viewModel = FocusIsleViewModel(
            repository,
            timeProvider = { mockTime },
            bootCountProvider = { mockBootCount }
        ).also { models.add(it) }
        viewModel.recoverActiveSession()

        val active = dao.getActiveFocusSession()
        assertNotNull(active)
        assertEquals(480_000L, active?.deadlineElapsedRealtime?.minus(mockTime))
    }

    @Test
    fun test8_expiredSameBootSession_completesOnce() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 15,
            deadlineElapsedRealtime = mockTime + 900_000L,
            remainingMillis = 900_000L,
            bootCount = mockBootCount
        )

        mockTime += 1_000_000L // deadline passed

        val viewModel = FocusIsleViewModel(
            repository,
            timeProvider = { mockTime },
            bootCountProvider = { mockBootCount }
        ).also { models.add(it) }
        viewModel.recoverActiveSession()

        assertNull(dao.getActiveFocusSession())
        val sessions = dao.observeAllFocusSessions().first()
        assertEquals(1, sessions.size)
        assertEquals(15, sessions[0].durationMinutes)
        assertEquals(3, sessions[0].sunlightEarned)
    }

    @Test
    fun test9_repeatedRecovery_doesNotAwardDuplicateSunlight() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 15,
            deadlineElapsedRealtime = mockTime + 900_000L,
            remainingMillis = 900_000L,
            bootCount = mockBootCount
        )
        mockTime += 1_000_000L

        val viewModel = FocusIsleViewModel(
            repository,
            timeProvider = { mockTime },
            bootCountProvider = { mockBootCount }
        ).also { models.add(it) }
        viewModel.recoverActiveSession()
        viewModel.recoverActiveSession()

        val sessions = dao.observeAllFocusSessions().first()
        assertEquals(1, sessions.size)
        val profile = dao.observePlayerProfile().first()
        assertEquals(3, profile?.sunlight)
    }

    @Test
    fun test10_bootCountMismatch_interruptsSessionWithoutRewards() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = mockTime + 1_500_000L,
            remainingMillis = 1_500_000L,
            bootCount = 5
        )
        mockTime += 2_000_000L // deadline passed, but reboot happened (bootCount = 6)

        val viewModel = FocusIsleViewModel(
            repository,
            timeProvider = { mockTime },
            bootCountProvider = { 6 }
        ).also { models.add(it) }
        viewModel.recoverActiveSession()

        assertNull(dao.getActiveFocusSession())
        val sessions = dao.observeAllFocusSessions().first()
        assertTrue(sessions.isEmpty())
        val profile = dao.observePlayerProfile().first()
        assertEquals(0, profile?.sunlight ?: 0)
    }

    @Test
    fun test11_pausedSession_remainsPausedDuringRecovery() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = mockTime + 1_500_000L,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )
        repository.pauseActiveFocusSession(1_500_000L)

        mockTime += 500_000L

        val viewModel = FocusIsleViewModel(
            repository,
            timeProvider = { mockTime },
            bootCountProvider = { mockBootCount }
        ).also { models.add(it) }
        viewModel.recoverActiveSession()

        val active = dao.getActiveFocusSession()
        assertEquals("PAUSED", active?.status)
        assertEquals(1_500_000L, active?.remainingMillis)
    }

    @Test
    fun test12_existingCompletedSessionHistoryRemainsIntact() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.completeFocusSession(25, sessionId)

        val sessions = dao.observeAllFocusSessions().first()
        assertEquals(1, sessions.size)
        assertEquals(25, sessions[0].durationMinutes)
    }

    @Test
    fun test13_staleCompletionCallback_doesNotClearNewerActiveSession() = runBlocking {
        val activeSessionId = UUID.randomUUID().toString()
        val staleSessionId = "stale-session-id-999"

        repository.startActiveFocusSession(
            sessionId = activeSessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = mockTime + 1_500_000L,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )

        mockTime += 2_000_000L // time passes past deadline

        // Stale completion callback with wrong session ID
        val completed = repository.completeActiveSessionSafely(
            durationMinutes = 25,
            sessionId = staleSessionId,
            expectedBootCount = mockBootCount,
            currentElapsedRealtime = mockTime
        )

        assertFalse(completed)
        // Active session remains unchanged
        assertNotNull(dao.getActiveFocusSession())
        assertEquals(activeSessionId, dao.getActiveFocusSession()?.sessionId)
    }

    @Test
    fun test14_conditionalReset_doesNotDeleteDifferentSession() = runBlocking {
        val activeSessionId = UUID.randomUUID().toString()
        val wrongSessionId = "wrong-session-id"

        repository.startActiveFocusSession(
            sessionId = activeSessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = mockTime + 1_500_000L,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )

        val resetWrong = repository.resetActiveFocusSession(wrongSessionId)
        assertFalse(resetWrong)
        assertNotNull(dao.getActiveFocusSession())

        val resetRight = repository.resetActiveFocusSession(activeSessionId)
        assertTrue(resetRight)
        assertNull(dao.getActiveFocusSession())
    }

    @Test
    fun test15_immediateRecalculationOnForegroundReturn() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25, // 1,500,000 ms
            deadlineElapsedRealtime = mockTime + 1_500_000L,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )

        // 5 minutes (300,000 ms) pass while backgrounded
        mockTime += 300_000L

        val viewModel = FocusIsleViewModel(
            repository,
            timeProvider = { mockTime },
            bootCountProvider = { mockBootCount }
        ).also { models.add(it) }
        viewModel.recoverActiveSession()

        // Evaluates remaining time immediately as 20 minutes (1,200,000 ms)
        assertEquals(1_200_000L, viewModel.remainingMillis.value)
        assertTrue(viewModel.isRunning.value)
    }
}
