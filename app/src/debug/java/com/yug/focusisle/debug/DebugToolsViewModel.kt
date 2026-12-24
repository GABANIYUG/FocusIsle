package com.yug.focusisle.debug

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yug.focusisle.data.local.FocusIsleDao
import com.yug.focusisle.data.local.FocusSession
import com.yug.focusisle.data.local.PlayerProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.UUID

class DebugToolsViewModel(
    private val dao: FocusIsleDao,
    private val context: Context
) : ViewModel() {

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage

    fun setDemoMode(enabled: Boolean) {
        DebugPreferences.setDemoMode(context, enabled)
        _statusMessage.value = if (enabled) "Switched to Demo Mode." else "Switched to Real Mode."
    }

    fun isDemoMode(): Boolean {
        return DebugPreferences.isDemoMode(context)
    }

    fun loadCompleteDemoProfile() {
        viewModelScope.launch {
            DebugDataSeeder.loadCompleteDemoProfile(dao)
            _statusMessage.value = "Demo profile loaded successfully.\n57 completed sessions\n1500 min focused\n45 available Sunlight\n8 owned objects\nLevel 5 island"
        }
    }

    fun resetDemoData() {
        viewModelScope.launch {
            DebugDataSeeder.resetDemoData(dao)
            _statusMessage.value = "Demo data reset successfully."
        }
    }

    fun addSunlight(amount: Int) {
        viewModelScope.launch {
            val current = dao.getPlayerProfileSnapshot() ?: PlayerProfile()
            dao.insertDefaultProfile(current.copy(sunlight = current.sunlight + amount))
            _statusMessage.value = "Added +$amount Sunlight."
        }
    }

    fun triggerLevelUpCelebration() {
        viewModelScope.launch {
            val profile = dao.getPlayerProfileSnapshot() ?: PlayerProfile()
            dao.insertDefaultProfile(profile.copy(lastAcknowledgedLevel = 1, islandLevel = 5))
            _statusMessage.value = "Triggered level-up celebration preview."
        }
    }

    fun simulateCompletedSession(minutes: Int) {
        viewModelScope.launch {
            val session = FocusSession(
                sessionId = UUID.randomUUID().toString(),
                durationMinutes = minutes,
                sunlightEarned = minutes / 5,
                completedAt = System.currentTimeMillis()
            )
            dao.recordCompletedSession(session)
            _statusMessage.value = "Simulated completed $minutes-minute session! +${minutes / 5} Sunlight."
        }
    }

    fun clearStatus() {
        _statusMessage.value = null
    }
}
