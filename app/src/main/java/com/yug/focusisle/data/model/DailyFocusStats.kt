package com.yug.focusisle.data.model

import java.time.LocalDate

data class DailyFocusStats(
    val date: LocalDate,
    val totalFocusMinutes: Int = 0,
    val completedSessionsCount: Int = 0,
    val totalSunlightEarned: Int = 0
)
