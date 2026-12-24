package com.yug.focusisle.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.yug.focusisle.MainActivity

object FocusIsleNotificationHelper {

    const val CHANNEL_ID = "focus_session_completion_channel"
    const val CHANNEL_NAME = "Focus Session Notifications"
    const val CHANNEL_DESCRIPTION = "Notifies you when your focus session completes and rewards are ready."

    /**
     * Idempotently creates the dedicated notification channel.
     */
    fun createNotificationChannel(context: Context) {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return

        val existingChannel = notificationManager.getNotificationChannel(CHANNEL_ID)
        if (existingChannel == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = CHANNEL_DESCRIPTION
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    /**
     * Checks if notification permission is granted or if the platform version does not require runtime permission.
     */
    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    /**
     * Creates an immutable PendingIntent to launch MainActivity when a notification is tapped.
     */
    fun createContentIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Constructs a notification builder for session completion without posting it.
     */
    fun buildCompletionNotification(
        context: Context,
        durationMinutes: Int,
        sunlightEarned: Int
    ): NotificationCompat.Builder {
        createNotificationChannel(context)

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Focus Session Complete! 🌱")
            .setContentText("You completed $durationMinutes minutes of deep focus and earned +$sunlightEarned Sunlight!")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(createContentIntent(context))
    }

    /**
     * Displays the focus session completion notification if permission is granted.
     */
    fun showCompletionNotification(
        context: Context,
        durationMinutes: Int,
        sunlightEarned: Int,
        notificationId: Int = 1001
    ) {
        if (!hasNotificationPermission(context)) return

        try {
            val builder = buildCompletionNotification(context, durationMinutes, sunlightEarned)
            val notificationManager = NotificationManagerCompat.from(context)
            notificationManager.notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked or check failed gracefully
        }
    }
}
