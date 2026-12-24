package com.yug.focusisle.notification

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.repository.FocusIsleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class FocusSessionAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != FocusSessionAlarmScheduler.ACTION_COMPLETE &&
            action != AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        ) return

        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val database = FocusIsleDatabase.getDatabase(context.applicationContext)
                val dao = database.focusIsleDao()
                val repository = FocusIsleRepository(dao)

                if (action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) {
                    val active = repository.getActiveFocusSession()
                    if (active != null && active.status == "RUNNING" &&
                        active.bootCount == getSystemBootCount(context) &&
                        active.deadlineElapsedRealtime != null
                    ) {
                        FocusSessionAlarmScheduler.scheduleCompletionAlarm(
                            context = context.applicationContext,
                            sessionId = active.sessionId,
                            durationMinutes = active.durationMinutes,
                            deadlineElapsedRealtime = active.deadlineElapsedRealtime
                        )
                    }
                    return@launch
                }

                val sessionId = intent.getStringExtra(FocusSessionAlarmScheduler.EXTRA_SESSION_ID) ?: return@launch
                if (sessionId.isBlank()) return@launch

                val activeSession = repository.getActiveFocusSession()
                val currentElapsed = SystemClock.elapsedRealtime()

                if (activeSession != null &&
                    activeSession.sessionId == sessionId &&
                    activeSession.status == "RUNNING" &&
                    activeSession.deadlineElapsedRealtime != null
                ) {
                    // Intent extras may be stale. Use the duration stored in Room.
                    val durationMinutes = activeSession.durationMinutes
                    val bootCount = getSystemBootCount(context)
                    if (activeSession.bootCount == bootCount) {
                        if (currentElapsed >= activeSession.deadlineElapsedRealtime) {
                            val completed = repository.completeActiveSessionSafely(
                                durationMinutes = durationMinutes,
                                sessionId = sessionId,
                                expectedBootCount = bootCount,
                                currentElapsedRealtime = currentElapsed
                            )

                            if (completed) {
                                val sunlightEarned = durationMinutes / 5
                                FocusIsleNotificationHelper.showCompletionNotification(
                                    context = context.applicationContext,
                                    durationMinutes = durationMinutes,
                                    sunlightEarned = sunlightEarned
                                )
                            }
                        } else {
                            FocusSessionAlarmScheduler.scheduleCompletionAlarm(
                                context = context.applicationContext,
                                sessionId = sessionId,
                                durationMinutes = activeSession.durationMinutes,
                                deadlineElapsedRealtime = activeSession.deadlineElapsedRealtime
                            )
                        }
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.e("FocusIsleAlarm", "Alarm processing failed", error)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun getSystemBootCount(context: Context): Int =
        android.provider.Settings.Global.getInt(
            context.contentResolver,
            android.provider.Settings.Global.BOOT_COUNT,
            0
        )
}
