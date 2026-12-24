package com.yug.focusisle.ui.viewmodel

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yug.focusisle.data.local.ActiveFocusSession
import com.yug.focusisle.data.local.FocusSession
import com.yug.focusisle.data.local.PlayerProfile
import com.yug.focusisle.data.model.DailyFocusStats
import com.yug.focusisle.data.model.WeeklyFocusStats
import com.yug.focusisle.data.repository.FocusIsleRepository
import com.yug.focusisle.notification.FocusIsleNotificationHelper
import com.yug.focusisle.notification.FocusSessionAlarmScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.util.UUID

class FocusIsleViewModel(
    private val repository: FocusIsleRepository,
    private val context: Context? = null,
    private val timeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val bootCountProvider: () -> Int = {
        if (context != null) {
            try {
                android.provider.Settings.Global.getInt(
                    context.contentResolver,
                    android.provider.Settings.Global.BOOT_COUNT,
                    0
                )
            } catch (_: Exception) {
                0
            }
        } else {
            0
        }
    }
) : ViewModel() {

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

    // Active focus session.
    val activeSession: StateFlow<ActiveFocusSession?> =
        repository.observeActiveFocusSession()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = null
            )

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

    private val initializationMutex = Mutex()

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
        viewModelScope.launch {
            try {
                initializationMutex.withLock {
                    repository.ensurePlayerProfile()
                    recoverActiveSession()
                    _isInitialized.value = true
                }
            } catch (_: Exception) {
                // Database closed or coroutine scope cancelled in test environment
            }
        }

        // Ticker coroutine to check deadline expiration and update remaining time in memory
        viewModelScope.launch {
            try {
                while (true) {
                    val session = repository.getActiveFocusSession()
                    if (session != null) {
                        val currentBoot = bootCountProvider()
                        if (session.bootCount != currentBoot) {
                            repository.resetActiveFocusSession(session.sessionId)
                            if (context != null) {
                                FocusSessionAlarmScheduler.cancelCompletionAlarm(context, session.sessionId)
                            }
                        } else if (session.status == "RUNNING" && session.deadlineElapsedRealtime != null) {
                            val now = timeProvider()
                            val remaining = session.deadlineElapsedRealtime - now
                            if (remaining <= 0L) {
                                val completed = repository.completeActiveSessionSafely(
                                    session.durationMinutes,
                                    session.sessionId,
                                    session.bootCount,
                                    now
                                )
                                if (completed && context != null) {
                                    FocusSessionAlarmScheduler.cancelCompletionAlarm(context, session.sessionId)
                                    val sunlightEarned = session.durationMinutes / 5
                                    FocusIsleNotificationHelper.showCompletionNotification(
                                        context,
                                        session.durationMinutes,
                                        sunlightEarned
                                    )
                                }
                                _isComplete.value = true
                                _isRunning.value = false
                                _remainingMillis.value = 0L
                            } else {
                                _remainingMillis.value = remaining
                                _isRunning.value = true
                                _isPaused.value = false
                                _isComplete.value = false
                            }
                        } else if (session.status == "PAUSED") {
                            _isRunning.value = false
                            _isPaused.value = true
                            _isComplete.value = false
                            _remainingMillis.value = session.remainingMillis
                        }
                    } else {
                        _isRunning.value = false
                        _isPaused.value = false
                    }
                    delay(250L)
                }
            } catch (_: Exception) {
                // Ignore cancellation / database close in test environment
            }
        }
    }

    suspend fun recoverActiveSession() {
        val session = repository.getActiveFocusSession() ?: return
        val currentBoot = bootCountProvider()

        if (session.bootCount != currentBoot) {
            repository.resetActiveFocusSession(session.sessionId)
            if (context != null) {
                FocusSessionAlarmScheduler.cancelCompletionAlarm(context, session.sessionId)
            }
            return
        }

        if (session.status == "RUNNING" && session.deadlineElapsedRealtime != null) {
            val now = timeProvider()
            val remaining = session.deadlineElapsedRealtime - now
            if (remaining <= 0L) {
                val completed = repository.completeActiveSessionSafely(
                    session.durationMinutes,
                    session.sessionId,
                    session.bootCount,
                    now
                )
                if (completed && context != null) {
                    FocusSessionAlarmScheduler.cancelCompletionAlarm(context, session.sessionId)
                    val sunlightEarned = session.durationMinutes / 5
                    FocusIsleNotificationHelper.showCompletionNotification(
                        context,
                        session.durationMinutes,
                        sunlightEarned
                    )
                }
                _isComplete.value = true
            } else {
                _remainingMillis.value = remaining
                _isRunning.value = true
                if (context != null) {
                    FocusSessionAlarmScheduler.scheduleCompletionAlarm(
                        context,
                        session.sessionId,
                        session.durationMinutes,
                        session.deadlineElapsedRealtime
                    )
                }
            }
        } else if (session.status == "PAUSED") {
            _remainingMillis.value = session.remainingMillis
            _isPaused.value = true
            if (context != null) {
                FocusSessionAlarmScheduler.cancelCompletionAlarm(context, session.sessionId)
            }
        }
    }

    fun startFocusSession(durationMinutes: Int) {
        if (durationMinutes <= 0) return
        viewModelScope.launch {
            while (!_isInitialized.value) {
                delay(10L)
            }
            if (repository.getActiveFocusSession() != null) return@launch

            val sessionId = UUID.randomUUID().toString()
            val totalMillis = durationMinutes * 60_000L
            val deadline = timeProvider() + totalMillis
            val bootCount = bootCountProvider()

            val started = repository.startActiveFocusSession(
                sessionId = sessionId,
                durationMinutes = durationMinutes,
                deadlineElapsedRealtime = deadline,
                remainingMillis = totalMillis,
                bootCount = bootCount
            )
            if (started) {
                if (context != null) {
                    FocusSessionAlarmScheduler.scheduleCompletionAlarm(
                        context,
                        sessionId,
                        durationMinutes,
                        deadline
                    )
                }
                _remainingMillis.value = totalMillis
                _isRunning.value = true
                _isPaused.value = false
                _isComplete.value = false
            }
        }
    }

    fun pauseFocusSession() {
        viewModelScope.launch {
            val session = repository.getActiveFocusSession() ?: return@launch
            if (session.status != "RUNNING") return@launch

            val deadline = session.deadlineElapsedRealtime ?: timeProvider()
            val remaining = maxOf(deadline - timeProvider(), 0L)
            val paused = repository.pauseActiveFocusSession(session.sessionId, remaining)
            if (paused) {
                if (context != null) {
                    FocusSessionAlarmScheduler.cancelCompletionAlarm(context, session.sessionId)
                }
                _remainingMillis.value = remaining
                _isRunning.value = false
                _isPaused.value = true
            }
        }
    }

    fun resumeFocusSession() {
        viewModelScope.launch {
            val session = repository.getActiveFocusSession() ?: return@launch
            if (session.status != "PAUSED") return@launch

            val remaining = session.remainingMillis
            val deadline = timeProvider() + remaining
            val resumed = repository.resumeActiveFocusSession(session.sessionId, deadline)
            if (resumed) {
                if (context != null) {
                    FocusSessionAlarmScheduler.scheduleCompletionAlarm(
                        context,
                        session.sessionId,
                        session.durationMinutes,
                        deadline
                    )
                }
                _remainingMillis.value = remaining
                _isRunning.value = true
                _isPaused.value = false
            }
        }
    }

    fun resetFocusSession() {
        viewModelScope.launch {
            val session = repository.getActiveFocusSession()
            if (session != null) {
                repository.resetActiveFocusSession(session.sessionId)
                if (context != null) {
                    FocusSessionAlarmScheduler.cancelCompletionAlarm(context, session.sessionId)
                }
            } else {
                repository.resetActiveFocusSession()
            }
            _remainingMillis.value = 0L
            _isRunning.value = false
            _isPaused.value = false
            _isComplete.value = false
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

    // Called when the timer finishes successfully.
    fun completeFocusSession(durationMinutes: Int, sessionId: String) {
        if (durationMinutes <= 0 || sessionId.isBlank()) return

        viewModelScope.launch {
            val session = repository.getActiveFocusSession()
            if (session != null && session.sessionId == sessionId) {
                repository.completeActiveSessionSafely(
                    durationMinutes,
                    sessionId,
                    session.bootCount,
                    timeProvider()
                )
            } else {
                repository.completeFocusSession(durationMinutes, sessionId)
            }
            if (context != null) {
                FocusSessionAlarmScheduler.cancelCompletionAlarm(context, sessionId)
            }
            _remainingMillis.value = 0L
            _isRunning.value = false
            _isPaused.value = false
            _isComplete.value = true
        }
    }
}

// Factory to create the ViewModel with its repository.
class FocusIsleViewModelFactory(
    private val repository: FocusIsleRepository,
    private val context: Context? = null,
    private val timeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val bootCountProvider: () -> Int = {
        if (context != null) {
            try {
                android.provider.Settings.Global.getInt(
                    context.contentResolver,
                    android.provider.Settings.Global.BOOT_COUNT,
                    0
                )
            } catch (_: Exception) {
                0
            }
        } else {
            0
        }
    }
) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(
        modelClass: Class<T>
    ): T {

        if (modelClass.isAssignableFrom(
                FocusIsleViewModel::class.java
            )
        ) {
            @Suppress("UNCHECKED_CAST")
            return FocusIsleViewModel(repository, context, timeProvider, bootCountProvider) as T
        }

        throw IllegalArgumentException(
            "Unknown ViewModel class: ${modelClass.name}"
        )
    }
}
