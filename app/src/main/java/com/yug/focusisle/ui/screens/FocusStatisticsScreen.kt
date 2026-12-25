package com.yug.focusisle.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yug.focusisle.data.model.DailyFocusStats
import com.yug.focusisle.data.model.WeeklyFocusStats
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val darkGreen = Color(0xFF183F34)
private val accentGreen = Color(0xFF24634E)
private val leaf = Color(0xFFE2EEDE)

@Composable
private fun Summary(minutes: Int, sessions: Int, sunlight: Int) {
    val stats = listOf("Minutes" to "$minutes", "Sessions" to "$sessions", "Sunlight" to "+$sunlight")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 252.dp * LocalDensity.current.fontScale
        if (wide) {
            Row(Modifier.fillMaxWidth()) {
                for ((name, amount) in stats) {
                    Column(Modifier.weight(1f)) {
                        Text(amount, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                            color = if (name == "Sunlight") Color(0xFF794B0B) else darkGreen)
                        Text(name, color = Color(0xFF4A6157), fontSize = 14.sp)
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((name, amount) in stats) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(name, Modifier.weight(1f), color = darkGreen)
                        Text(amount, fontWeight = FontWeight.Bold, color = darkGreen)
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekPlot(days: List<DailyFocusStats>, selected: Long, select: (Long) -> Unit) {
    val peak = (days.maxOfOrNull { it.totalFocusMinutes } ?: 0).coerceAtLeast(1)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val horizontal = maxWidth < (48.dp * days.size.toFloat()) * scale.coerceAtLeast(1f) ||
            peak >= 1000
        // Each day has a full-size touch target. On narrow screens put minutes beside the bars.
        @Composable
        fun Day(day: DailyFocusStats, modifier: Modifier) {
            val num = day.totalFocusMinutes
            val fraction = (num.toFloat() / peak).coerceIn(0f,1f)
            val id = day.date.toEpochDay()
            val chosen = id == selected
            val today = day.date == days.last().date
            val name = day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
            val barColor = if (chosen) accentGreen else Color(0xFF5D8872)
            val slot = modifier.clip(RoundedCornerShape(10.dp))
                .background(if (chosen) leaf else Color.Transparent)
                .selectable(selected = chosen, role = Role.RadioButton, onClick = { select(id) })
                .semantics(mergeDescendants = true) {
                    stateDescription = if (today) "Today, $num minutes" else
                        day.date.format(DateTimeFormatter.ofPattern("d MMMM")) + ", $num minutes"
                }
            if (horizontal) {
                Row(slot.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, Modifier.width(46.dp * scale), color = darkGreen,
                        fontSize = 14.sp, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal)
                    Box(Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFF1F3EB))) {
                        if (num > 0) Box(Modifier.fillMaxHeight().fillMaxWidth(fraction)
                            .clip(RoundedCornerShape(8.dp)).background(barColor))
                    }
                    Text("$num", color = darkGreen, fontWeight = FontWeight.Bold)
                }
            } else {
                Column(slot.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$num", fontSize = 13.sp, color = darkGreen)
                    // Only the plot area scales. The value and weekday never compete for height.
                    Box(Modifier.fillMaxWidth().height(104.dp), contentAlignment = Alignment.BottomCenter) {
                        if (num > 0) Box(Modifier.width(21.dp).fillMaxHeight(fraction)
                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)).background(barColor))
                    }
                    Text(name, fontSize = 13.sp, color = darkGreen,
                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        if (horizontal) {
            Column { days.forEach { Day(it, Modifier) } }
        } else {
            Row { days.forEach { Day(it, Modifier.weight(1f)) } }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FocusStatisticsScreen(
    todayStats: DailyFocusStats,
    weeklyStats: WeeklyFocusStats,
    onBack: () -> Unit,
    onStartFocus: () -> Unit
) {
    val days = weeklyStats.dailyStats
    var dateKey by rememberSaveable { mutableStateOf<Long?>(null) }
    val selected = days.firstOrNull { it.date.toEpochDay() == dateKey } ?: days.lastOrNull() ?: todayStats
    val active = days.count { it.completedSessionsCount > 0 }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Your week", style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold, color = darkGreen)
        }
        item {
            Surface(color = leaf, shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Today", color = darkGreen, fontWeight = FontWeight.Bold)
                    Summary(todayStats.totalFocusMinutes, todayStats.completedSessionsCount,
                        todayStats.totalSunlightEarned)
                    if (todayStats.completedSessionsCount == 0)
                        Text("Your first session today will appear here.", color = darkGreen)
                }
            }
        }
        item {
            Surface(color = Color.White, shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Last 7 days  ·  $active active", fontWeight = FontWeight.Bold, color = darkGreen)
                    Summary(weeklyStats.totalFocusMinutes, weeklyStats.totalCompletedSessionsCount,
                        weeklyStats.totalSunlightEarned)
                    HorizontalDivider(color = leaf)
                    Text("Focus minutes by day", color = darkGreen, fontWeight = FontWeight.Bold)
                    if (days.isEmpty()) {
                        Text("Loading your week…", color = darkGreen)
                    } else {
                        val details = remember { BringIntoViewRequester() }
                        var taps by remember { mutableIntStateOf(0) }
                        LaunchedEffect(taps) {
                            if (taps > 0) details.bringIntoView()
                        }
                        WeekPlot(days, selected.date.toEpochDay()) {
                            dateKey = it
                            taps++
                        }
                        Text("Tap a day for details", color = Color(0xFF50695D), fontSize = 14.sp)
                        Surface(modifier = Modifier.bringIntoViewRequester(details),
                            color = Color(0xFFF1F6ED), shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite }) {
                                Text(selected.date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")),
                                    color = darkGreen, fontWeight = FontWeight.Bold)
                                val unit = if (selected.completedSessionsCount == 1) "session" else "sessions"
                                Text("${selected.totalFocusMinutes} min  ·  ${selected.completedSessionsCount} $unit  ·  +${selected.totalSunlightEarned} Sunlight",
                                    color = darkGreen, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }
        item {
            Button(onClick = onStartFocus, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                Text("Start Focus")
            }
        }
    }
}
