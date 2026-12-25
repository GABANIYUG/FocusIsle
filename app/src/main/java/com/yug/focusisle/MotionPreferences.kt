package com.yug.focusisle

import android.animation.ValueAnimator
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

internal data class IslandMotion(
    val reduced: Boolean = false,
    val systemAnimations: Boolean = true,
    val foreground: Boolean = true,
    val change: (Boolean) -> Unit = {}
) {
    val animate: Boolean get() = foreground && systemAnimations && !reduced
}

internal val LocalIslandMotion = compositionLocalOf { IslandMotion() }

@Composable
internal fun MotionPreferences(content: @Composable () -> Unit) {
    val app = LocalContext.current.applicationContext
    val prefs = remember(app) { app.getSharedPreferences("focusisle_display", Context.MODE_PRIVATE) }
    var reduced by remember(prefs) { mutableStateOf(prefs.getBoolean("reduce_motion", false)) }
    var foreground by remember { mutableStateOf(false) }
    var systemAnimations by remember { mutableStateOf(ValueAnimator.areAnimatorsEnabled()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        systemAnimations = ValueAnimator.areAnimatorsEnabled()
        foreground = true
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { foreground = false }
    val motion = remember(reduced, systemAnimations, foreground, prefs) {
        IslandMotion(reduced, systemAnimations, foreground) { enabled ->
            reduced = enabled
            prefs.edit { putBoolean("reduce_motion", enabled) }
        }
    }
    CompositionLocalProvider(LocalIslandMotion provides motion, content = content)
}

@Composable
internal fun MotionSetting() {
    val motion = LocalIslandMotion.current
    Row(Modifier.fillMaxWidth().toggleable(
        value = motion.reduced, role = Role.Switch, onValueChange = motion.change
    ).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Reduce motion", Modifier.weight(1f), fontWeight = FontWeight.Bold)
        Switch(checked = motion.reduced, onCheckedChange = null)
    }
    Text(when {
        motion.reduced -> "Island sparkles stay still. Progress and list changes appear instantly."
        !motion.systemAnimations -> "Animations are off in Android settings."
        else -> "Island effects follow Android animation settings."
    })
}
