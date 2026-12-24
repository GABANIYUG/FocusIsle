package com.yug.focusisle.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "owned_island_objects")
data class OwnedIslandObject(
    @PrimaryKey
    val instanceId: String,
    val itemId: String,
    val purchasedAt: Long,
    val gridX: Int? = null,
    val gridY: Int? = null
)
