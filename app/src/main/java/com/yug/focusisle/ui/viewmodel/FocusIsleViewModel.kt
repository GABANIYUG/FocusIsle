package com.yug.focusisle.ui.viewmodel

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yug.focusisle.data.local.ActiveFocusSession
import com.yug.focusisle.data.local.FocusSession
import com.yug.focusisle.data.local.IslandProject
import com.yug.focusisle.data.local.PlayerProfile
import com.yug.focusisle.data.model.DailyFocusStats
import com.yug.focusisle.data.model.WeeklyFocusStats
import com.yug.focusisle.data.repository.FocusIsleRepository
import com.yug.focusisle.notification.FocusIsleNotificationHelper
import com.yug.focusisle.notification.FocusSessionAlarmScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.util.UUID

// Retain only the application context, even if a caller passes an Activity.
private class TimerPlatform(context: Context?) {
    private val app = context?.applicationContext

    fun schedule(session: ActiveFocusSession) {
        val deadline = session.deadlineElapsedRealtime ?: return
        app?.let {
            FocusSessionAlarmScheduler.scheduleCompletionAlarm(
                it, session.sessionId, session.durationMinutes, deadline
            )
        }
    }

    fun cancel(id: String) {
        app?.let { FocusSessionAlarmScheduler.cancelCompletionAlarm(it, id) }
    }

    fun notifyCompletion(session: FocusSession) {
        app?.let {
            FocusIsleNotificationHelper.showCompletionNotification(
                it, session.durationMinutes, session.sunlightEarned
            )
        }
    }
}

private fun bootReader(context: Context?): () -> Int {
    val resolver = context?.applicationContext?.contentResolver ?: return { 0 }
    return {
        android.provider.Settings.Global.getInt(
            resolver, android.provider.Settings.Global.BOOT_COUNT, 0
        )
    }
}

class FocusIsleViewModel(
    private val repository: FocusIsleRepository,
    context: Context? = null,
    private val timeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val bootCountProvider: () -> Int = bootReader(context)
) : ViewModel() {
    private val platform = TimerPlatform(context)

    // Player information.
    val playerProfile: StateFlow<PlayerProfile?> =
        repository.observePlayerProfile()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = null
            )

    // Today's focus statistics.
    val todayFocusStats: StateFlow<DailyFocusStats> =
        repository.observeTodayFocusStats()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = DailyFocusStats(date = LocalDate.now())
            )

    // Rolling 7-calendar-day focus statistics.
    val weeklyFocusStats: StateFlow<WeeklyFocusStats> =
        repository.observeWeeklyFocusStats()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = WeeklyFocusStats(
                    dailyStats = emptyList(),
                    totalFocusMinutes = 0,
                    totalCompletedSessionsCount = 0,
                    totalSunlightEarned = 0,
                    todayStats = DailyFocusStats(date = LocalDate.now())
                )
            )

    // Today's completed focus minutes.
    val todayFocusMinutes: StateFlow<Int> =
        repository.observeTodayFocusMinutes()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = 0
            )

    // Recent focus sessions.
    val recentFocusSessions: StateFlow<List<FocusSession>> =
        repository.observeRecentFocusSessions(100)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

    // Complete session history.
    val focusSessions: StateFlow<List<FocusSession>> =
        repository.observeAllFocusSessions()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

    // One Room observer feeds both navigation and the timer.
    private val _activeSession = MutableStateFlow<ActiveFocusSession?>(null)
    val activeSession: StateFlow<ActiveFocusSession?> = _activeSession

    val projects: StateFlow<List<IslandProject>?> = repository.observeProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _projectMessage = MutableStateFlow<String?>(null)
    val projectMessage: StateFlow<String?> = _projectMessage

    fun dismissProjectMessage() {
        _projectMessage.value = null
    }

    fun chooseProject(id: String) {
        viewModelScope.launch {
            try {
                _projectMessage.value = null
                val started = timerLock.withLock { repository.chooseProject(id) }
                if (!started) {
                    _projectMessage.value = "Check your project, inventory and timer. You can switch between sessions."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.e("FocusIsleProject", "Activation failed", error)
                _projectMessage.value = "Couldn’t select this project. Try again."
            }
        }
    }

    // Owned island objects.
    val ownedIslandObjects: StateFlow<List<com.yug.focusisle.data.local.OwnedIslandObject>> =
        repository.observeOwnedIslandObjects()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

    // Total owned objects count.
    val totalOwnedObjectsCount: StateFlow<Int> =
        repository.observeTotalOwnedObjectsCount()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = 0
            )

    // Placed island objects.
    val placedObjects: StateFlow<List<com.yug.focusisle.data.local.OwnedIslandObject>> =
        repository.observePlacedObjects()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

    // Inventory (unplaced) island objects.
    val inventoryObjects: StateFlow<List<com.yug.focusisle.data.local.OwnedIslandObject>> =
        repository.observeInventoryObjects()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

    // Initialization & recovery state
    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized

    private val timerLock = Mutex()
    private var ticker: Job? = null
    private var observer: Job? = null
    private var visible = true
    private var trackedId: String? = null

    private val _timerError = MutableStateFlow<String?>(null)
    val timerError: StateFlow<String?> = _timerError
    private val _completedSession = MutableStateFlow<FocusSession?>(null)
    val completedSession: StateFlow<FocusSession?> = _completedSession

    // Timer UI State flows
    private val _remainingMillis = MutableStateFlow(0L)
    val remainingMillis: StateFlow<Long> = _remainingMillis

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused

    private val _isComplete = MutableStateFlow(false)
    val isComplete: StateFlow<Boolean> = _isComplete

    init {
        timerAction { ensureReady() }
        watchSession()
    }

    private fun reportFailure(error: Exception) {
        if (error is CancellationException) throw error
        android.util.Log.e("FocusIsleTimer", "Could not sync the focus timer", error)
        _timerError.value = "Couldn’t sync the timer. Retry to check the saved session."
    }

    private fun watchSession() {
        if (observer?.isActive == true) return
        observer = viewModelScope.launch {
            try {
                repository.observeActiveFocusSession().distinctUntilChanged().collect { row ->
                    // A queued emission can be older than a button action. Re-read under
                    // the lock only if the observed row differs from the displayed state.
                    runLocked {
                        if (row != _activeSession.value) reconcile()
                    }
                }
            } catch (error: Exception) {
                reportFailure(error)
            }
        }
    }

    private suspend fun runLocked(action: suspend () -> Unit) {
        try {
            timerLock.withLock { action() }
        } catch (error: Exception) {
            reportFailure(error)
        }
    }

    private fun timerAction(action: suspend () -> Unit) {
        viewModelScope.launch { runLocked(action) }
    }

    private suspend fun ensureReady() {
        if (_isInitialized.value) return
        repository.ensurePlayerProfile()
        reconcile(reschedule = true)
        _isInitialized.value = true
    }

    private suspend fun recover() {
        if (_isInitialized.value) reconcile(reschedule = true) else ensureReady()
        _timerError.value = null
    }

    suspend fun recoverActiveSession() = withContext(Dispatchers.Main.immediate) {
        timerLock.withLock { recover() }
    }

    fun onHostResumed(restoredId: String? = null) {
        visible = true
        watchSession()
        timerAction {
            // Only look up the specific session the previous Activity was tracking.
            if (trackedId == null && _completedSession.value == null) trackedId = restoredId
            recover()
        }
    }

    fun onHostStopped() {
        visible = false
        ticker?.cancel()
        ticker = null
    }

    fun retryTimerSync() {
        watchSession()
        timerAction { recover() }
    }

    fun dismissTimerError() {
        _timerError.value = null
    }

    private fun display(row: ActiveFocusSession?, left: Long, result: FocusSession? = null) {
        ticker?.cancel()
        ticker = null
        _activeSession.value = row
        _remainingMillis.value = left.coerceAtLeast(0L)
        _isPaused.value = row?.status == "PAUSED"
        _isRunning.value = row?.status == "RUNNING"
        _completedSession.value = result
        _isComplete.value = result != null
    }

    // All writes are serialized in this ViewModel. The Room transaction is the
    // final authority when the receiver, a second ViewModel or recovery competes.
    private suspend fun reconcile(reschedule: Boolean = false) {
        val row = repository.getActiveFocusSession()
        if (row == null) {
            val id = trackedId
            val result = if (id == null) {
                _completedSession.value
            } else {
                repository.completedSessionById(id)
            }
            trackedId = null
            display(null, 0L, result)
            return
        }

        trackedId = row.sessionId
        val boot = bootCountProvider()
        if (row.bootCount != boot) {
            if (repository.resetActiveFocusSession(row.sessionId)) {
                trackedId = null
                display(null, 0L)
                platform.cancel(row.sessionId)
            } else {
                // The receiver may have removed the row before our reset.
                display(null, 0L, repository.completedSessionById(row.sessionId))
            }
            return
        }
        if (row.status == "PAUSED") {
            display(row, row.remainingMillis)
            if (reschedule) platform.cancel(row.sessionId)
            return
        }
        check(row.status == "RUNNING")
        val deadline = checkNotNull(row.deadlineElapsedRealtime)
        val now = timeProvider()
        if (deadline > now) {
            display(row, deadline - now)
            if (visible) startTicker(deadline)
            if (reschedule) platform.schedule(row)
            return
        }

        val won = repository.completeActiveSessionSafely(
            row.durationMinutes, row.sessionId, boot, now
        )
        val result = repository.completedSessionById(row.sessionId)
        if (result == null) {
            // A pause or reset can beat the completion transaction. No reward UI.
            val latest = repository.getActiveFocusSession()
            if (latest == null) {
                trackedId = null
                display(null, 0L)
            } else {
                check(latest != row) { "Expired session was not committed" }
                // Reconcile the new row in a separate turn after releasing the lock.
                timerAction { reconcile() }
            }
            return
        }
        trackedId = null
        display(null, 0L, result)
        if (won) {
            platform.cancel(row.sessionId)
            platform.notifyCompletion(result)
        }
    }

    private fun startTicker(deadline: Long) {
        ticker = viewModelScope.launch {
            while (isActive) {
                val left = deadline - timeProvider()
                if (left <= 0L) {
                    // A separate job owns the transaction. Stopping the display or
                    // receiving Room invalidation must never cancel that transaction.
                    timerAction { reconcile() }
                    return@launch
                }
                _remainingMillis.value = left
                // The UI rounds up to whole seconds. Wake at the next visible change.
                delay((left - 1L) % 1_000L + 1L)
            }
        }
    }

    fun startFocusSession(durationMinutes: Int) = startFocusSession(durationMinutes) {}

    fun setDailyGoal(minutes: Int) {
        timerAction { repository.setDailyGoal(minutes) }
    }

    fun saveReflection(sessionId: String, answer: String?) {
        timerAction {
            if (repository.saveReflection(sessionId, answer)) {
                val result = _completedSession.value
                if (result?.sessionId == sessionId) {
                    _completedSession.value = result.copy(reflection = answer)
                }
            }
        }
    }

    fun startFocusSession(durationMinutes: Int, onReady: (Int) -> Unit) =
        startFocusSession(durationMinutes, null, onReady)

    fun startFocusSession(durationMinutes: Int, intention: String?, onReady: (Int) -> Unit) {
        if (durationMinutes <= 0) return
        timerAction {
            ensureReady()
            val id = UUID.randomUUID().toString()
            val total = durationMinutes * 60_000L
            val started = repository.startActiveFocusSession(
                id, durationMinutes, timeProvider() + total, total, bootCountProvider(), intention
            )
            if (started) trackedId = id
            reconcile(reschedule = true)
            _activeSession.value?.let { onReady(it.durationMinutes) }
        }
    }

    fun pauseFocusSession() {
        val id = _activeSession.value?.sessionId ?: return
        timerAction {
            val row = repository.getActiveFocusSession()
            if (row != null && row.sessionId == id && row.status == "RUNNING" &&
                row.bootCount == bootCountProvider()
            ) {
                val left = checkNotNull(row.deadlineElapsedRealtime) - timeProvider()
                // A late pause must not strand a zero-length paused session.
                if (left > 0L) repository.pauseActiveFocusSession(id, left)
            }
            reconcile(reschedule = true)
        }
    }

    fun resumeFocusSession() {
        val id = _activeSession.value?.sessionId ?: return
        timerAction {
            val row = repository.getActiveFocusSession()
            if (row != null && row.sessionId == id && row.status == "PAUSED" &&
                row.bootCount == bootCountProvider()
            ) {
                repository.resumeActiveFocusSession(id, timeProvider() + row.remainingMillis)
            }
            reconcile(reschedule = true)
        }
    }

    fun resetFocusSession() = resetFocusSession {}

    fun resetFocusSession(onReset: () -> Unit) {
        val id = _activeSession.value?.sessionId ?: return
        timerAction {
            if (repository.resetActiveFocusSession(id)) {
                trackedId = null
                display(null, 0L)
                platform.cancel(id)
                onReset()
            }
            reconcile()
        }
    }

    // Purchase an island catalog item.
    fun buyIslandItem(itemId: String, onResult: (Boolean) -> Unit = {}) {
        if (itemId.isBlank()) return
        viewModelScope.launch {
            val success = repository.buyIslandItem(itemId)
            onResult(success)
        }
    }

    // Place an object on the island grid.
    fun placeObject(instanceId: String, x: Int, y: Int, onResult: (Boolean) -> Unit = {}) {
        if (instanceId.isBlank()) return
        viewModelScope.launch {
            val success = repository.placeObject(instanceId, x, y)
            onResult(success)
        }
    }

    // Return an object to inventory.
    fun returnToInventory(instanceId: String, onResult: (Boolean) -> Unit = {}) {
        if (instanceId.isBlank()) return
        viewModelScope.launch {
            val success = repository.returnToInventory(instanceId)
            onResult(success)
        }
    }

    // Acknowledge level-up celebration.
    fun acknowledgeLevelUp(level: Int) {
        viewModelScope.launch {
            repository.acknowledgeLevelUp(level)
        }
    }

    // A delayed callback cannot create a reward for a reset or unrelated session.
    fun completeFocusSession(durationMinutes: Int, sessionId: String) {
        if (durationMinutes <= 0 || sessionId.isBlank()) return
        timerAction {
            val row = repository.getActiveFocusSession() ?: return@timerAction
            if (row.sessionId == sessionId && row.durationMinutes == durationMinutes) {
                reconcile()
            }
        }
    }
}

class FocusIsleViewModelFactory(
    private val repository: FocusIsleRepository,
    context: Context? = null,
    private val timeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val bootCountProvider: () -> Int = bootReader(context)
) : ViewModelProvider.Factory {
    private val app = context?.applicationContext

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(FocusIsleViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return FocusIsleViewModel(repository, app, timeProvider, bootCountProvider) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
