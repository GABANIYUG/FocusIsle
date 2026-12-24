package com.yug.focusisle.data.model

object FocusOptions {
    val durations = listOf(15, 25, 45, 60)
    val goals = listOf(0, 30, 60, 90, 120)
    val intentions = listOf("Study", "Work", "Read", "Other")
    val reflections = listOf("Yes", "Partly")
    const val BREAK_MILLIS = 300_000L

    fun breakRemaining(deadline: Long, now: Long): Long =
        (deadline - now).coerceIn(0L, BREAK_MILLIS)
}
