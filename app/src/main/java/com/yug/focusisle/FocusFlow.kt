package com.yug.focusisle

import android.os.SystemClock
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.yug.focusisle.data.local.FocusSession
import com.yug.focusisle.data.local.IslandProject
import com.yug.focusisle.data.model.IslandProjectConfig
import com.yug.focusisle.data.model.FocusOptions
import com.yug.focusisle.ui.components.ExactAlarmSettingCard
import com.yug.focusisle.ui.components.NotificationPermissionPromptDialog
import com.yug.focusisle.ui.components.NotificationSettingCard
import com.yug.focusisle.ui.viewmodel.FocusIsleViewModel
import kotlinx.coroutines.delay

private val Pine = Color(0xFF183F34)
private val Fern = Color(0xFF24634E)
private val Mint = Color(0xFFE1EEDF)
private val SecondaryInk = Color(0xFF456257)

@Composable
private fun Choices(labels: List<String>, value: String?, choose: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val count = when {
            maxWidth >= 328.dp * scale && labels.size == 4 -> 4
            maxWidth >= 168.dp * scale -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (line in labels.chunked(count)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (label in line) {
                        val picked = value == label
                        Surface(
                            onClick = { choose(label) },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                .semantics { selected = picked },
                            color = if (picked) Fern else Color.White
                        ) {
                            Box(Modifier.padding(8.dp), contentAlignment = Alignment.Center) {
                                Text(label, textAlign = TextAlign.Center, fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (picked) Color.White else Pine)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FocusPreferences(goal: Int, onGoal: (Int) -> Unit, close: () -> Unit) {
    var prompt by rememberSaveable { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    Dialog(onDismissRequest = close) {
        Surface(shape = RoundedCornerShape(26.dp), color = Color(0xFFF7F5EC)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Focus settings", style = MaterialTheme.typography.headlineSmall,
                        color = Pine, fontWeight = FontWeight.Bold)
                    Text("Daily goal", color = Pine, fontWeight = FontWeight.Bold)
                    Text("Only completed minutes count. Missing a goal costs nothing.", color = SecondaryInk)
                    val labels = FocusOptions.goals.map { if (it == 0) "Off" else "$it min" }
                    Choices(labels, if (goal == 0) "Off" else "$goal min") { label ->
                        onGoal(FocusOptions.goals[labels.indexOf(label)])
                    }
                    Text("Alerts", color = Pine, fontWeight = FontWeight.Bold)
                    Text("You can start and earn Sunlight with both permissions off.", color = SecondaryInk)
                    key(revision) {
                        NotificationSettingCard(onRequestPermission = { prompt = true })
                    }
                    ExactAlarmSettingCard()
                    HorizontalDivider()
                    MotionSetting()
                    HorizontalDivider()
                    PrivacyPanel()
                }
                Button(onClick = close, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    .heightIn(min = 48.dp)) { Text("Done") }
            }
        }
    }
    if (prompt) {
        NotificationPermissionPromptDialog(
            onDismiss = { prompt = false }, onPermissionResult = { revision++ }
        )
    }
}

@Composable
internal fun PrivacyPanel() {
    val context = LocalContext.current
    var details by rememberSaveable { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { details = !details },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(if (details) "Hide privacy details" else "Privacy & data")
    }
    if (details) {
        Text("Your data", fontWeight = FontWeight.Bold, color = Pine)
        Text("FocusIsle saves sessions, intentions, reflections, goals and island progress on this device. You can focus offline without an account.",
            color = SecondaryInk)
        Text("Backup and transfer", fontWeight = FontWeight.Bold, color = Pine)
        Text("Depending on device settings, Android may back up or transfer your focus history, island and preferences. Restoring a backup ends any unfinished timer without adding a reward. Manage backups in Android Settings.",
            color = SecondaryInk)
        Text("Manage local data", fontWeight = FontWeight.Bold, color = Pine)
        Text("App info lets you review permissions and storage. Clearing storage permanently removes local history, purchases and postcards from this device.",
            color = SecondaryInk)
        TextButton(onClick = {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null))
            try {
                context.startActivity(intent)
            } catch (_: android.content.ActivityNotFoundException) {
                failed = true
            }
        }) { Text("Open Android app info") }
        if (failed) Text("Open Android Settings, then Apps and FocusIsle.", color = Pine)
    }
}

@Composable
fun FocusSessionScreen(
    onBack: () -> Unit,
    onStartTimer: (Int, String?) -> Unit,
    initialMinutes: Int = 25,
    goal: Int = 60,
    onGoal: (Int) -> Unit = {},
    project: IslandProject? = null
) {
    var duration by rememberSaveable(initialMinutes) {
        mutableIntStateOf(initialMinutes.takeIf { it in FocusOptions.durations } ?: 25)
    }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    if (settings) FocusPreferences(goal, onGoal) { settings = false }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            TextButton(onClick = onBack) { Text("Back to Home") }
            Text("What needs your attention?", color = Pine, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.headlineSmall)
            Text("Optional · Tap again to clear", color = SecondaryInk)
            Choices(FocusOptions.intentions, tag) { tag = if (tag == it) null else it }
            Text("Pick a duration", fontWeight = FontWeight.Bold, color = Pine)
            Choices(FocusOptions.durations.map { "$it min" }, "$duration min") {
                duration = it.substringBefore(" ").toInt()
            }
            Surface(color = Mint, shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${tag ?: "Focus"} · $duration minutes", color = Pine,
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Earn ${duration / 5} Sunlight on completion.", color = SecondaryInk)
                    val spec = project?.let { IslandProjectConfig.find(it.projectId) }
                    if (project != null && project.completedAt == null && spec != null) {
                        val remaining = spec.goal - project.minutes
                        Text(if (duration >= remaining)
                            "This session will complete ${spec.title}."
                            else "${spec.title} · ${remaining - duration} min will remain.",
                            color = Pine, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            TextButton(onClick = { settings = true }) { Text("Daily goal and alerts") }
            Text("No permissions needed to begin.", color = SecondaryInk, fontSize = 14.sp)
        }
        Button(onClick = { onStartTimer(duration, tag) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)
                .heightIn(min = 56.dp), shape = RoundedCornerShape(18.dp)) {
            Text("Begin Focus", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
    }
}

@Composable
internal fun ClockFace(millis: Long, caption: String) {
    val seconds = (millis.coerceAtLeast(0L) + 999L) / 1_000L
    Surface(Modifier.fillMaxWidth(), color = Mint, shape = RoundedCornerShape(30.dp)) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val minutes = seconds / 60L
            val rest = seconds % 60L
            val spoken = listOfNotNull(
                if (minutes > 0L) "$minutes " + (if (minutes == 1L) "minute" else "minutes") else null,
                if (rest > 0L || minutes == 0L) "$rest " + (if (rest == 1L) "second" else "seconds") else null
            ).joinToString(" ")
            // Read on demand. A live region here would interrupt the user's work every second.
            Text("%02d:%02d".format(minutes, rest),
                modifier = Modifier.clearAndSetSemantics { contentDescription = "$spoken remaining" },
                color = Pine, fontWeight = FontWeight.Bold,
                fontSize = (54f / LocalDensity.current.fontScale.coerceAtLeast(1f)).sp,
                maxLines = 1)
            Text(caption, color = SecondaryInk, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun FocusTimerScreen(
    durationMinutes: Int,
    onBack: () -> Unit,
    viewModel: FocusIsleViewModel,
    onHome: () -> Unit = onBack
) {
    val left by viewModel.remainingMillis.collectAsState()
    val active by viewModel.activeSession.collectAsState()
    val initialized by viewModel.isInitialized.collectAsState()
    val completed by viewModel.completedSession.collectAsState()
    val projects by viewModel.projects.collectAsState()
    val result = completed
    if (result != null) {
        key(result.sessionId) {
            SessionResult(result, { answer -> viewModel.saveReflection(result.sessionId, answer) },
                onHome, project = projects?.find { it.lastSessionId == result.sessionId })
        }
        return
    }
    val session = active
    val paused = session?.status == "PAUSED"
    var confirmEnd by rememberSaveable(session?.sessionId) { mutableStateOf(false) }
    if (confirmEnd && session != null) {
        AlertDialog(onDismissRequest = { confirmEnd = false },
            title = { Text("End this session?") },
            text = { Text("Ending early gives no Sunlight. Your past sessions stay safe.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmEnd = false
                    viewModel.resetFocusSession { onHome() }
                }) { Text("End session") }
            },
            dismissButton = {
                TextButton(onClick = { confirmEnd = false }) { Text("Keep focusing") }
            })
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
        TextButton(onClick = onHome, modifier = Modifier.align(Alignment.Start)) { Text("Back to Home") }
        if (session == null) {
            Text(if (initialized) "No active session." else "Restoring your $durationMinutes min timer…",
                color = SecondaryInk)
            if (initialized) Button(onClick = onBack) { Text("Choose a session") }
        } else {
            Text("${session.intention ?: "Focus"} · ${if (paused) "Paused" else "In focus"}",
                fontWeight = FontWeight.SemiBold, color = Pine)
            ClockFace(left, if (paused) "Take your time." else "One thing at a time.")
            Button(onClick = {
                if (paused) viewModel.resumeFocusSession() else viewModel.pauseFocusSession()
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(if (paused) "Resume" else "Pause")
            }
            TextButton(onClick = { confirmEnd = true }) { Text("End without rewards") }
        }
    }
}

@Composable
fun SessionResult(
    result: FocusSession,
    onReflection: (String?) -> Unit,
    onHome: () -> Unit,
    project: IslandProject? = null
) {
    var deadline by rememberSaveable(result.sessionId) { mutableLongStateOf(0L) }
    BackHandler {
        deadline = 0L
        onHome()
    }
    if (deadline > 0L) {
        RestScreen(deadline) {
            deadline = 0L
            onHome()
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Text("Session complete", color = Fern, fontWeight = FontWeight.SemiBold)
        Text("${result.durationMinutes} minutes · ${result.intention ?: "Focus"}",
            style = MaterialTheme.typography.headlineMedium, color = Pine, fontWeight = FontWeight.Bold)
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = Mint) {
            Text("+${result.sunlightEarned} Sunlight", Modifier.padding(22.dp),
                style = MaterialTheme.typography.headlineSmall, color = Pine,
                fontWeight = FontWeight.Bold)
        }
        if (project != null && project.lastSessionId == result.sessionId) {
            ProjectResult(project)
        }
        Text("Did you make progress?", color = Pine, fontWeight = FontWeight.Bold)
        Choices(FocusOptions.reflections + "Skip", result.reflection ?: "Skip") { label ->
            onReflection(label.takeUnless { it == "Skip" })
        }
        Text("Your answer is optional. Your reward is already saved.", color = SecondaryInk)
        Button(onClick = { deadline = SystemClock.elapsedRealtime() + FocusOptions.BREAK_MILLIS },
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) { Text("Take a 5-minute break") }
        OutlinedButton(onClick = onHome, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
            Text("Back to Home")
        }
    }
}

@Composable
private fun RestScreen(deadline: Long, finish: () -> Unit) {
    var now by remember(deadline) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var visible by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        now = SystemClock.elapsedRealtime()
        visible = true
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { visible = false }
    LaunchedEffect(deadline, visible) {
        while (visible) {
            now = SystemClock.elapsedRealtime()
            val remaining = FocusOptions.breakRemaining(deadline, now)
            if (remaining == 0L) break
            delay((remaining - 1L) % 1000L + 1L)
        }
    }
    val remaining = FocusOptions.breakRemaining(deadline, now)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
        Text("Take a breath", style = MaterialTheme.typography.headlineMedium, color = Pine)
        ClockFace(remaining, if (remaining > 0L) "Rest your eyes." else "Break complete")
        Text("Breaks are silent and earn no Sunlight.", color = SecondaryInk)
        Button(onClick = finish, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(if (remaining > 0L) "Skip break" else "Back to Home")
        }
    }
}
