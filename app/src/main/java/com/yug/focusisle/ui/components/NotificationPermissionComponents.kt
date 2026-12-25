package com.yug.focusisle.ui.components

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.yug.focusisle.notification.FocusIsleNotificationHelper
import com.yug.focusisle.notification.FocusSessionAlarmScheduler
import androidx.core.net.toUri

private fun notificationsOn(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    val channel = manager.getNotificationChannel(FocusIsleNotificationHelper.CHANNEL_ID)
    return FocusIsleNotificationHelper.hasNotificationPermission(context) &&
        manager.areNotificationsEnabled() && channel?.importance != NotificationManager.IMPORTANCE_NONE
}

@Composable
fun NotificationPermissionPromptDialog(
    onDismiss: () -> Unit,
    onPermissionResult: (Boolean) -> Unit
) {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        LaunchedEffect(Unit) {
            onPermissionResult(notificationsOn(context))
            onDismiss()
        }
        return
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted -> onPermissionResult(granted)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enable completion alerts?") },
        text = { Text("Get a notification when your focus session ends. You can focus and earn Sunlight with alerts off.") },
        confirmButton = {
            Button(onClick = { request.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Enable") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } }
    )
}

@Composable
private fun AccessPanel(
    title: String,
    enabled: Boolean,
    offText: String,
    settingsIntent: Intent,
    request: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var error by remember { mutableStateOf(false) }
    fun openSettings() {
        error = false
        try {
            context.startActivity(settingsIntent)
        } catch (_: ActivityNotFoundException) {
            error = true
        } catch (_: SecurityException) {
            error = true
        }
    }
    Surface(color = if (enabled) Color.White else Color(0xFFFFF1CE),
        shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title + if (enabled) "  ·  Enabled" else "  ·  Off",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                fontWeight = FontWeight.Bold, color = Color(0xFF183F34))
            if (!enabled) {
                Text(offText, fontSize = 14.sp, color = Color(0xFF514B38))
                if (request != null) {
                    Button(onClick = request, modifier = Modifier.fillMaxWidth()) { Text("Enable alerts") }
                }
                OutlinedButton(onClick = { openSettings() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Open settings")
                }
                if (error) Text("Open Android Settings and find FocusIsle under Apps.",
                    color = Color(0xFF863312))
            }
        }
    }
}

@Composable
fun NotificationSettingCard(onRequestPermission: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(notificationsOn(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { enabled = notificationsOn(context) }
    val request = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !FocusIsleNotificationHelper.hasNotificationPermission(context)) onRequestPermission else null
    AccessPanel(
        title = "Completion alerts", enabled = enabled,
        offText = "Get a notification when your session ends.",
        settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        request = request
    )
}

@Composable
fun ExactAlarmSettingCard() {
    val context = LocalContext.current

    var enabled by remember {
        mutableStateOf(
            FocusSessionAlarmScheduler.canScheduleExactAlarms(context)
        )
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        enabled =
            FocusSessionAlarmScheduler.canScheduleExactAlarms(context)
    }

    AccessPanel(
        title = "Exact alarms",
        enabled = enabled,
        offText = "Allow precise timing for background alerts. " +
                "You can still start a session without it.",
        settingsIntent = Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            "package:${context.packageName}".toUri()
        )
    )
}
