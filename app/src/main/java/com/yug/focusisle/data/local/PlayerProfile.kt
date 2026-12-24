package com.yug.focusisle.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "player_profile")
data class PlayerProfile(

    @PrimaryKey
    val id: Int = 1,
    val sunlight: Int = 0,
    val totalFocusMinutes: Int = 0,
    val islandLevel: Int = 1,
    val lastAcknowledgedLevel: Int = 1,
    @androidx.room.ColumnInfo(defaultValue = "60")
    val dailyGoalMinutes: Int = 60,
    @androidx.room.ColumnInfo(defaultValue = "25")
    val lastFocusMinutes: Int = 25

)
