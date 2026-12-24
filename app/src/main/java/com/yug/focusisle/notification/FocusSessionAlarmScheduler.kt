package com.yug.focusisle.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

object FocusSessionAlarmScheduler {

    const val ACTION_COMPLETE = "com.yug.focusisle.ACTION_FOCUS_SESSION_COMPLETE"
    const val EXTRA_SESSION_ID = "EXTRA_SESSION_ID"
    const val EXTRA_DURATION_MINUTES = "EXTRA_DURATION_MINUTES"

    /**
     * Checks if exact alarm scheduling is allowed on Android 12+ (API 31+).
     */
    fun canScheduleExactAlarms(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            alarmManager?.canScheduleExactAlarms() ?: false
        } else {
            true
        }
    }

    /**
     * Creates an immutable PendingIntent with unique Uri data identity for a session.
     */
    fun createAlarmPendingIntent(
        context: Context,
        sessionId: String,
        durationMinutes: Int
    ): PendingIntent {
        val intent = Intent(context, FocusSessionAlarmReceiver::class.java).apply {
            action = ACTION_COMPLETE
            data = Uri.parse("focusisle://session/$sessionId")
            putExtra(EXTRA_SESSION_ID, sessionId)
            putExtra(EXTRA_DURATION_MINUTES, durationMinutes)
        }
        val requestCode = sessionId.hashCode()
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Schedules a completion alarm for a running focus session using SystemClock.elapsedRealtime().
     */
    fun scheduleCompletionAlarm(
        context: Context,
        sessionId: String,
        durationMinutes: Int,
        deadlineElapsedRealtime: Long
    ) {
        if (sessionId.isBlank() || durationMinutes <= 0) return

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = createAlarmPendingIntent(context, sessionId, durationMinutes)

        if (canScheduleExactAlarms(context)) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    deadlineElapsedRealtime,
                    pendingIntent
                )
            } catch (_: SecurityException) {
                // Fallback safely to inexact alarm if exact alarm permission is revoked
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    deadlineElapsedRealtime,
                    pendingIntent
                )
            }
        } else {
            // Best-effort inexact fallback
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                deadlineElapsedRealtime,
                pendingIntent
            )
        }
    }

    /**
     * Cancels an existing completion alarm for a session.
     */
    fun cancelCompletionAlarm(context: Context, sessionId: String) {
        if (sessionId.isBlank()) return

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = createAlarmPendingIntent(context, sessionId, 0)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }
}
