package com.yug.focusisle.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "active_focus_sessions")
data class ActiveFocusSession(
    @PrimaryKey
    val id: Int = 1,
    val sessionId: String,
    val durationMinutes: Int,
    val status: String, // "RUNNING" or "PAUSED"
    val deadlineElapsedRealtime: Long?,
    val remainingMillis: Long,
    val bootCount: Int,
    val createdAtEpochMillis: Long,
    val intention: String? = null
)
