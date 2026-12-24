package com.yug.focusisle

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.repository.FocusIsleRepository
import com.yug.focusisle.ui.viewmodel.FocusIsleViewModel
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusIsleTimerReliabilityTest {
    private lateinit var db: FocusIsleDatabase
    private lateinit var repo: FocusIsleRepository
    private val models = mutableListOf<FocusIsleViewModel>()
    private val clock = AtomicLong(1_000L)
    private val boot = AtomicInteger(7)

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            FocusIsleDatabase::class.java
        ).build()
        repo = FocusIsleRepository(db.focusIsleDao())
    }

    @After
    fun tearDown() {
        runBlocking {
            for (model in models) {
                model.viewModelScope.coroutineContext[Job]?.cancelAndJoin()
            }
        }
        db.close()
    }

    private suspend fun start() {
        assertTrue(repo.startActiveFocusSession("A", 15, 901_000L, 900_000L, 7))
    }

    private suspend fun model(): FocusIsleViewModel {
        val vm = FocusIsleViewModel(repo, timeProvider = { clock.get() },
            bootCountProvider = { boot.get() })
        models.add(vm)
        withTimeout(5_000L) { vm.isInitialized.first { it } }
        return vm
    }

    @Test
    fun twoConcurrentStartsOnlyOneWins() = runBlocking {
        val results = listOf("A", "B").map { id ->
            async(Dispatchers.IO) {
                repo.startActiveFocusSession(id, 15, 901_000L, 900_000L, 7)
            }
        }.awaitAll()
        assertEquals(1, results.count { it })
        val winningId = if (results.first()) "A" else "B"
        assertEquals(winningId, repo.getActiveFocusSession()?.sessionId)
    }

    @Test
    fun wrongDurationCannotInflateReward() = runBlocking {
        start()
        assertFalse(repo.completeActiveSessionSafely(60, "A", 7, 901_000L))
        assertNotNull(repo.getActiveFocusSession())
        assertNull(repo.completedSessionById("A"))
    }

    @Test
    fun receiverWinsWhileStoppedAndResumeDoesNotPayTwice() = runBlocking {
        start()
        val vm = model()
        withContext(Dispatchers.Main) { vm.onHostStopped() }
        clock.set(901_000L)
        assertTrue(repo.completeActiveSessionSafely(15, "A", 7, clock.get()))
        withTimeout(5_000L) { vm.isComplete.first { it } }
        withContext(Dispatchers.Main) { vm.onHostResumed() }
        vm.recoverActiveSession()
        assertEquals("A", vm.completedSession.value?.sessionId)
        assertNull(vm.activeSession.value)
        assertEquals(1, repo.observeAllFocusSessions().first().size)
        assertEquals(3, repo.observePlayerProfile().first()?.sunlight)
    }

    @Test
    fun resetAndStaleCallbackNeverCreateHistory() = runBlocking {
        start()
        val vm = model()
        withContext(Dispatchers.Main) { vm.resetFocusSession() }
        withTimeout(5_000L) { vm.activeSession.first { it == null } }
        clock.set(950_000L)
        withContext(Dispatchers.Main) { vm.completeFocusSession(15, "A") }
        vm.recoverActiveSession()
        assertFalse(vm.isComplete.value)
        assertNull(repo.completedSessionById("A"))
        assertEquals(0, repo.observePlayerProfile().first()?.sunlight)
    }

    @Test
    fun pauseResumeAndRebootUseSavedDeadline() = runBlocking {
        start()
        val vm = model()
        clock.set(31_000L)
        withContext(Dispatchers.Main) { vm.pauseFocusSession() }
        withTimeout(5_000L) { vm.isPaused.first { it } }
        clock.addAndGet(500_000L)
        vm.recoverActiveSession()
        assertEquals(870_000L, vm.remainingMillis.value)
        withContext(Dispatchers.Main) { vm.resumeFocusSession() }
        withTimeout(5_000L) { vm.isRunning.first { it } }
        assertEquals(1_401_000L, repo.getActiveFocusSession()?.deadlineElapsedRealtime)
        boot.incrementAndGet()
        vm.recoverActiveSession()
        assertFalse(vm.isRunning.value)
        assertFalse(vm.isComplete.value)
        assertNull(repo.getActiveFocusSession())
        assertNull(repo.completedSessionById("A"))
    }

    @Test
    fun stoppedDisplayWaitsForResumeThenCatchesUp() = runBlocking {
        start()
        val vm = model()
        withContext(Dispatchers.Main) { vm.onHostStopped() }
        clock.set(121_000L)
        delay(1_200L)
        assertEquals(900_000L, vm.remainingMillis.value)
        withContext(Dispatchers.Main) { vm.onHostResumed() }
        withTimeout(5_000L) { vm.remainingMillis.first { it == 780_000L } }
        assertFalse(vm.isComplete.value)
    }

    @Test
    fun restoredIdMustMatchCommittedHistory() = runBlocking {
        start()
        assertTrue(repo.completeActiveSessionSafely(15, "A", 7, 901_000L))
        val vm = model()
        withContext(Dispatchers.Main) { vm.onHostResumed("B") }
        vm.recoverActiveSession()
        assertFalse(vm.isComplete.value)
        withContext(Dispatchers.Main) { vm.onHostResumed("A") }
        withTimeout(5_000L) { vm.isComplete.first { it } }
        assertEquals(3, vm.completedSession.value?.sunlightEarned)
    }

    @Test
    fun foregroundTickerFinishesAtDeadlineWithoutManualRefresh() = runBlocking {
        start()
        val vm = model()
        clock.set(901_000L)
        withTimeout(5_000L) { vm.isComplete.first { it } }
        assertNull(repo.getActiveFocusSession())
        assertEquals(3, repo.observePlayerProfile().first()?.sunlight)
        assertEquals(1, repo.observeAllFocusSessions().first().size)
    }

    @Test
    fun failedRecoveryCanBeRetriedWithoutRemovingSession() = runBlocking {
        start()
        val vm = FocusIsleViewModel(repo, timeProvider = { clock.get() },
            bootCountProvider = {
                check(boot.get() >= 0)
                boot.get()
            })
        models.add(vm)
        withTimeout(5_000L) { vm.isInitialized.first { it } }
        boot.set(-1)
        withContext(Dispatchers.Main) { vm.onHostResumed() }
        withTimeout(5_000L) { vm.timerError.first { it != null } }
        assertNotNull(repo.getActiveFocusSession())
        boot.set(7)
        withContext(Dispatchers.Main) { vm.retryTimerSync() }
        withTimeout(5_000L) { vm.timerError.first { it == null } }
        assertTrue(vm.isRunning.value)
        assertNull(repo.completedSessionById("A"))
    }

    @Test
    fun pauseAtDeadlineCannotLeaveAZeroLengthPause() = runBlocking {
        start()
        val vm = model()
        withContext(Dispatchers.Main) {
            vm.onHostStopped()
            clock.set(901_000L)
            vm.pauseFocusSession()
        }
        withTimeout(5_000L) { vm.isComplete.first { it } }
        assertFalse(vm.isPaused.value)
        assertNull(repo.getActiveFocusSession())
        assertEquals(3, repo.completedSessionById("A")?.sunlightEarned)
    }
}
