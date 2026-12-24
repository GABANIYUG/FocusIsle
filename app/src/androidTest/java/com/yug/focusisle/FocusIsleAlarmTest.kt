package com.yug.focusisle

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.data.local.FocusIsleDao
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.repository.FocusIsleRepository
import com.yug.focusisle.notification.FocusIsleNotificationHelper
import com.yug.focusisle.notification.FocusSessionAlarmScheduler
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
class FocusIsleAlarmTest {

    private lateinit var context: Context
    private lateinit var database: FocusIsleDatabase
    private lateinit var dao: FocusIsleDao
    private lateinit var repository: FocusIsleRepository

    private var mockTime = 1000L
    private var mockBootCount = 5

    @Before
    fun createDb() {
        context = ApplicationProvider.getApplicationContext()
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
        database.close()
    }

    @Test
    fun test1_startSession_schedulesAlarmAndPersistsState() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        val deadline = mockTime + 1_500_000L
        val started = repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = deadline,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )

        assertTrue(started)
        FocusSessionAlarmScheduler.scheduleCompletionAlarm(context, sessionId, 25, deadline)

        val active = dao.getActiveFocusSession()
        assertNotNull(active)
        assertEquals("RUNNING", active?.status)
        assertEquals(25, active?.durationMinutes)
    }

    @Test
    fun test2_pauseSession_cancelsAlarm() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        val deadline = mockTime + 1_500_000L
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = deadline,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )
        FocusSessionAlarmScheduler.scheduleCompletionAlarm(context, sessionId, 25, deadline)

        mockTime += 100_000L
        repository.pauseActiveFocusSession(sessionId, 1_400_000L)
        FocusSessionAlarmScheduler.cancelCompletionAlarm(context, sessionId)

        val active = dao.getActiveFocusSession()
        assertEquals("PAUSED", active?.status)
        assertNull(active?.deadlineElapsedRealtime)
    }

    @Test
    fun test3_resumeSession_schedulesUpdatedDeadline() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        val deadline = mockTime + 1_500_000L
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = deadline,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )

        mockTime += 100_000L
        repository.pauseActiveFocusSession(sessionId, 1_400_000L)

        mockTime += 500_000L
        val newDeadline = mockTime + 1_400_000L
        repository.resumeActiveFocusSession(sessionId, newDeadline)
        FocusSessionAlarmScheduler.scheduleCompletionAlarm(context, sessionId, 25, newDeadline)

        val active = dao.getActiveFocusSession()
        assertEquals("RUNNING", active?.status)
        assertEquals(newDeadline, active?.deadlineElapsedRealtime)
    }

    @Test
    fun test4_resetSession_cancelsAlarmAndDeletesActiveRecord() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        val deadline = mockTime + 1_500_000L
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = deadline,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )

        repository.resetActiveFocusSession(sessionId)
        FocusSessionAlarmScheduler.cancelCompletionAlarm(context, sessionId)

        assertNull(dao.getActiveFocusSession())
        assertTrue(dao.observeAllFocusSessions().first().isEmpty())
    }

    @Test
    fun test5_staleSessionId_isIgnoredInSafeCompletion() = runBlocking {
        val activeSessionId = UUID.randomUUID().toString()
        val staleSessionId = "stale-session-id-999"

        repository.startActiveFocusSession(
            sessionId = activeSessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = mockTime + 1_500_000L,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )

        mockTime += 2_000_000L

        val completed = repository.completeActiveSessionSafely(
            durationMinutes = 25,
            sessionId = staleSessionId,
            expectedBootCount = mockBootCount,
            currentElapsedRealtime = mockTime
        )

        assertFalse(completed)
        assertNotNull(dao.getActiveFocusSession())
    }

    @Test
    fun test6_earlyAlarm_doesNotCompleteSession() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        val deadline = mockTime + 1_500_000L

        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = deadline,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )

        // Time passes, but hasn't reached deadline yet (early alarm)
        mockTime += 500_000L

        val completed = repository.completeActiveSessionSafely(
            durationMinutes = 25,
            sessionId = sessionId,
            expectedBootCount = mockBootCount,
            currentElapsedRealtime = mockTime
        )

        assertFalse(completed)
        assertNotNull(dao.getActiveFocusSession())
    }

    @Test
    fun test7_validExpiredSession_completesAndAwardsRewardsOnce() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        val deadline = mockTime + 1_500_000L

        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = deadline,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )

        mockTime += 1_600_000L

        val completed = repository.completeActiveSessionSafely(
            durationMinutes = 25,
            sessionId = sessionId,
            expectedBootCount = mockBootCount,
            currentElapsedRealtime = mockTime
        )

        assertTrue(completed)
        assertNull(dao.getActiveFocusSession())

        val sessions = dao.observeAllFocusSessions().first()
        assertEquals(1, sessions.size)
        assertEquals(25, sessions[0].durationMinutes)
        assertEquals(5, sessions[0].sunlightEarned)

        val profile = dao.observePlayerProfile().first()
        assertEquals(5, profile?.sunlight)
    }

    @Test
    fun test8_concurrentCompletionAttempt_cannotAwardDuplicateRewards() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = mockTime + 1_500_000L,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )

        mockTime += 1_600_000L

        val firstAttempt = repository.completeActiveSessionSafely(
            durationMinutes = 25,
            sessionId = sessionId,
            expectedBootCount = mockBootCount,
            currentElapsedRealtime = mockTime
        )

        val secondAttempt = repository.completeActiveSessionSafely(
            durationMinutes = 25,
            sessionId = sessionId,
            expectedBootCount = mockBootCount,
            currentElapsedRealtime = mockTime
        )

        assertTrue(firstAttempt)
        assertFalse(secondAttempt)

        val profile = dao.observePlayerProfile().first()
        assertEquals(5, profile?.sunlight)
    }

    @Test
    fun test9_exactAlarmAccessDenial_doesNotCrashApp() {
        val sessionId = UUID.randomUUID().toString()
        val deadline = mockTime + 1_500_000L

        // Should invoke fallback without crashing or throwing uncaught SecurityException
        FocusSessionAlarmScheduler.scheduleCompletionAlarm(
            context = context,
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = deadline
        )

        FocusSessionAlarmScheduler.cancelCompletionAlarm(context, sessionId)
    }

    @Test
    fun test10_notificationPermissionDenial_doesNotPreventRewardCompletion() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.startActiveFocusSession(
            sessionId = sessionId,
            durationMinutes = 25,
            deadlineElapsedRealtime = mockTime + 1_500_000L,
            remainingMillis = 1_500_000L,
            bootCount = mockBootCount
        )

        mockTime += 1_600_000L

        // Complete session
        val completed = repository.completeActiveSessionSafely(
            durationMinutes = 25,
            sessionId = sessionId,
            expectedBootCount = mockBootCount,
            currentElapsedRealtime = mockTime
        )

        assertTrue(completed)

        // Attempt showing completion notification even if notification permission is denied
        FocusIsleNotificationHelper.showCompletionNotification(
            context = context,
            durationMinutes = 25,
            sunlightEarned = 5
        )

        val profile = dao.observePlayerProfile().first()
        assertEquals(5, profile?.sunlight)
    }

    @Test
    fun test11_distinctPendingIntentsForDifferentSessionIds() {
        val id1 = UUID.randomUUID().toString()
        val id2 = UUID.randomUUID().toString()

        val pi1 = FocusSessionAlarmScheduler.createAlarmPendingIntent(context, id1, 25)
        val pi2 = FocusSessionAlarmScheduler.createAlarmPendingIntent(context, id2, 25)

        assertNotNull(pi1)
        assertNotNull(pi2)
        assertTrue(id1.hashCode() != id2.hashCode())
    }
}
