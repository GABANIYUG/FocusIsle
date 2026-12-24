package com.yug.focusisle.data.model

data class WeeklyFocusStats(
    val dailyStats: List<DailyFocusStats>,
    val totalFocusMinutes: Int,
    val totalCompletedSessionsCount: Int,
    val totalSunlightEarned: Int,
    val todayStats: DailyFocusStats
)
