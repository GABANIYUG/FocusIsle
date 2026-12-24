package com.yug.focusisle

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.notification.FocusIsleNotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusIsleNotificationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun test1_createNotificationChannel_isCreatedAndIdempotent() {
        FocusIsleNotificationHelper.createNotificationChannel(context)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = manager.getNotificationChannel(FocusIsleNotificationHelper.CHANNEL_ID)

        assertNotNull(channel)
        assertEquals(FocusIsleNotificationHelper.CHANNEL_NAME, channel.name)
        assertEquals(FocusIsleNotificationHelper.CHANNEL_DESCRIPTION, channel.description)

        // Repeat channel creation to test idempotency
        FocusIsleNotificationHelper.createNotificationChannel(context)
        val channelSecondCall = manager.getNotificationChannel(FocusIsleNotificationHelper.CHANNEL_ID)
        assertNotNull(channelSecondCall)
    }

    @Test
    fun test2_hasNotificationPermission_returnsNonNullForApiLevel() {
        val hasPermission = FocusIsleNotificationHelper.hasNotificationPermission(context)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            assertTrue(hasPermission)
        }
    }

    @Test
    fun test3_buildCompletionNotification_constructsValidBuilder() {
        val builder = FocusIsleNotificationHelper.buildCompletionNotification(
            context = context,
            durationMinutes = 25,
            sunlightEarned = 5
        )

        assertNotNull(builder)
        val notification = builder.build()
        assertNotNull(notification)
    }
}
