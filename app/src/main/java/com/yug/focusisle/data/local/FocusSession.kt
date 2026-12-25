
package com.yug.focusisle.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "focus_sessions",
    indices = [
        Index(value = ["completedAt"]),
        Index(value = ["sessionId"], unique = true)
    ]
)
data class FocusSession(

    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val sessionId: String,

    val durationMinutes: Int,

    val sunlightEarned: Int,

    val completedAt: Long,
    val intention: String? = null,
    val reflection: String? = null

)
