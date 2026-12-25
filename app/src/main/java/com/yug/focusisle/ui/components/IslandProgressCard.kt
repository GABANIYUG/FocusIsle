package com.yug.focusisle.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yug.focusisle.data.model.IslandProgressionConfig

@Composable
fun IslandProgressCard(
    totalFocusMinutes: Int,
    islandLevel: Int,
    modifier: Modifier = Modifier
) {
    val currentLevel = IslandProgressionConfig.calculateLevel(totalFocusMinutes).coerceAtLeast(islandLevel)
    val currentMilestone = IslandProgressionConfig.getMilestone(currentLevel)
    val nextMilestone = IslandProgressionConfig.getNextMilestone(currentLevel)
    val targetProgressFraction = IslandProgressionConfig.getProgressFraction(totalFocusMinutes, currentLevel)

    val animatedProgress = if (com.yug.focusisle.LocalIslandMotion.current.animate) {
        animateFloatAsState(
            targetValue = targetProgressFraction,
            animationSpec = tween(durationMillis = 800),
            label = "IslandProgressAnimation"
        ).value
    } else targetProgressFraction

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Level $currentLevel  ·  ${currentMilestone.unlockTitle}",
                fontWeight = FontWeight.Bold, color = Color(0xFF183F34), fontSize = 17.sp)
            Text("$totalFocusMinutes total focus minutes", fontSize = 14.sp,
                color = Color(0xFF50695D))
            LinearProgressIndicator(
                progress = { animatedProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = Color(0xFF24634E),
                trackColor = Color(0xFFDCEBDD),
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
            )
            val summary = if (nextMilestone == null) {
                "All island scenery unlocked"
            } else {
                val remaining = (nextMilestone.requiredFocusMinutes - totalFocusMinutes).coerceAtLeast(0)
                "$remaining min until ${nextMilestone.unlockTitle}"
            }
            Text(summary, fontSize = 14.sp, color = Color(0xFF76501B), fontWeight = FontWeight.SemiBold)
        }
    }
}
