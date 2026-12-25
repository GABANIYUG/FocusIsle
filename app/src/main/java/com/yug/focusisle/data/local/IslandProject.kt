package com.yug.focusisle.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

// A completed row is also its dated postcard. Reopening it never issues a reward.
@Entity(tableName = "island_projects")
data class IslandProject(
    @PrimaryKey val projectId: String,
    val minutes: Int = 0,
    val lastSessionId: String? = null,
    val lastCredit: Int = 0,
    val completedAt: Long? = null,
    @androidx.room.ColumnInfo(defaultValue = "0") val selected: Boolean = false
)
