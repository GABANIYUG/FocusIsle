package com.yug.focusisle

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.core.view.WindowCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.yug.focusisle.debug.DebugToolsScreen
import com.yug.focusisle.debug.DebugToolsViewModel
import com.yug.focusisle.ui.screens.FocusStatisticsScreen
import com.yug.focusisle.ui.screens.IslandBuilderScreen
import com.yug.focusisle.ui.screens.IslandScene
import com.yug.focusisle.ui.screens.IslandShopScreen
import com.yug.focusisle.ui.theme.FocusIsleTheme
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.ViewModelProvider
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.local.FocusSession
import com.yug.focusisle.data.local.IslandProject
import com.yug.focusisle.data.model.IslandProjectConfig
import com.yug.focusisle.data.repository.FocusIsleRepository
import com.yug.focusisle.notification.FocusIsleNotificationHelper
import com.yug.focusisle.ui.components.IslandProgressCard
import com.yug.focusisle.ui.viewmodel.FocusIsleViewModel
import com.yug.focusisle.ui.viewmodel.FocusIsleViewModelFactory

class MainActivity : ComponentActivity() {
    private lateinit var focusModel: FocusIsleViewModel
    private var restoredTimerId: String? = null

    override fun onResume() {
        super.onResume()
        focusModel.onHostResumed(restoredTimerId)
        restoredTimerId = null
    }

    override fun onStop() {
        focusModel.onHostStopped()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        val id = focusModel.activeSession.value?.sessionId
            ?: focusModel.completedSession.value?.sessionId
            ?: restoredTimerId
        outState.putString("focusisle.trackedSession", id)
        super.onSaveInstanceState(outState)
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (android.os.Build.VERSION.SDK_INT < 35) {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        // 1. Get the Room database and initialize notification channel.
        val database = FocusIsleDatabase.getDatabase(
            applicationContext
        )

        FocusIsleNotificationHelper.createNotificationChannel(
            applicationContext
        )

        // 2. Create the repository.
        val repository = FocusIsleRepository(
            database.focusIsleDao()
        )

        // 3. Create the ViewModel.
        val factory = FocusIsleViewModelFactory(repository, applicationContext)

        val viewModel = ViewModelProvider(
            this,
            factory
        )[FocusIsleViewModel::class.java]

        focusModel = viewModel
        restoredTimerId = savedInstanceState?.getString("focusisle.trackedSession")

        // 4. Display the application.
        setContent {
            FocusIsleTheme(darkTheme = false, dynamicColor = false) {
                FocusIsleApp(viewModel, database)
            }
        }
    }
}

sealed interface Screen {
    sealed interface MainTab : Screen {
        data object Home : MainTab
        data object History : MainTab
        data object Insights : MainTab
        data object Shop : MainTab
    }
    data object FocusSession : Screen
    data class FocusTimer(val durationMinutes: Int) : Screen
    data object IslandBuilder : Screen
    data object DebugTools : Screen
}

val ScreenSaver = Saver<Screen, String>(
    save = { screen ->
        when (screen) {
            Screen.MainTab.Home -> "home"
            Screen.MainTab.History -> "history"
            Screen.MainTab.Insights -> "insights"
            Screen.MainTab.Shop -> "shop"
            Screen.FocusSession -> "focus_session"
            is Screen.FocusTimer -> "focus_timer:${screen.durationMinutes}"
            Screen.IslandBuilder -> "island_builder"
            Screen.DebugTools -> "debug_tools"
        }
    },
    restore = { route ->
        when {
            route == "home" -> Screen.MainTab.Home
            route == "history" -> Screen.MainTab.History
            route == "insights" -> Screen.MainTab.Insights
            route == "shop" -> Screen.MainTab.Shop
            route == "focus_session" -> Screen.FocusSession
            route == "island_builder" -> Screen.IslandBuilder
            route == "debug_tools" -> Screen.DebugTools
            route.startsWith("focus_timer:") -> {
                val minutes = route.substringAfter("focus_timer:").toIntOrNull() ?: 25
                Screen.FocusTimer(minutes)
            }
            else -> Screen.MainTab.Home
        }
    }
)

@Composable
fun FocusIsleApp(viewModel: FocusIsleViewModel, database: FocusIsleDatabase) {
    val context = LocalContext.current

    var currentScreen by rememberSaveable(stateSaver = ScreenSaver) {
        mutableStateOf<Screen>(Screen.MainTab.Home)
    }

    val tabState = rememberSaveableStateHolder()
    val isDebug = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    BackHandler(enabled = currentScreen != Screen.MainTab.Home && currentScreen != Screen.IslandBuilder) {
        currentScreen = Screen.MainTab.Home
    }

    // Observe database values through the ViewModel.
    val playerProfile by viewModel.playerProfile.collectAsState()
    val todayFocusMinutes by viewModel.todayFocusMinutes.collectAsState()
    val recentFocusSessions by viewModel.recentFocusSessions.collectAsState()
    val todayFocusStats by viewModel.todayFocusStats.collectAsState()
    val weeklyFocusStats by viewModel.weeklyFocusStats.collectAsState()
    val activeSession by viewModel.activeSession.collectAsState()
    val ownedIslandObjects by viewModel.ownedIslandObjects.collectAsState()
    val placedObjects by viewModel.placedObjects.collectAsState()
    val inventoryObjects by viewModel.inventoryObjects.collectAsState()

    val projects by viewModel.projects.collectAsState()
    val project = projects?.let { IslandProjectConfig.current(it) }
    val lighthouse = projects?.find { it.projectId == IslandProjectConfig.FIRST_LIGHT }
    val projectMessage by viewModel.projectMessage.collectAsState()
    projectMessage?.let { message ->
        AlertDialog(onDismissRequest = viewModel::dismissProjectMessage,
            title = { Text("Island projects") }, text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissProjectMessage) { Text("OK") }
            })
    }

    val lastMinutes = playerProfile?.lastFocusMinutes
        ?.takeIf { it in com.yug.focusisle.data.model.FocusOptions.durations } ?: 25
    val goalMinutes = playerProfile?.dailyGoalMinutes ?: 60
    val lastResult by viewModel.completedSession.collectAsState()
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    if (settingsOpen) FocusPreferences(goalMinutes, viewModel::setDailyGoal) { settingsOpen = false }

    val timerError by viewModel.timerError.collectAsState()
    timerError?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissTimerError,
            title = { Text("Timer needs attention") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { viewModel.retryTimerSync() }) { Text("Retry") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissTimerError) { Text("Close") }
            }
        )
    }

    val isMainTab = currentScreen is Screen.MainTab

    Scaffold(
        containerColor = Color(0xFFF7F5EC),
        bottomBar = {
            if (isMainTab) {
                NavigationBar(
                    containerColor = Color.White,
                    contentColor = Color(0xFF304D38)
                ) {
                    NavigationBarItem(
                        selected = currentScreen == Screen.MainTab.Home,
                        onClick = { currentScreen = Screen.MainTab.Home },
                        icon = { Icon(painterResource(R.drawable.fi_nav_home), contentDescription = null) },
                        label = { Text("Home") },
                        colors = NavigationBarItemDefaults.colors(
                            unselectedIconColor = Color(0xFF53695E),
                            unselectedTextColor = Color(0xFF53695E),
                            selectedIconColor = Color(0xFF304D38),
                            selectedTextColor = Color(0xFF304D38),
                            indicatorColor = Color(0xFFDCEBDD)
                        )
                    )
                    NavigationBarItem(
                        selected = currentScreen == Screen.MainTab.History,
                        onClick = { currentScreen = Screen.MainTab.History },
                        icon = { Icon(painterResource(R.drawable.fi_nav_history), contentDescription = null) },
                        label = { Text("History") },
                        colors = NavigationBarItemDefaults.colors(
                            unselectedIconColor = Color(0xFF53695E),
                            unselectedTextColor = Color(0xFF53695E),
                            selectedIconColor = Color(0xFF304D38),
                            selectedTextColor = Color(0xFF304D38),
                            indicatorColor = Color(0xFFDCEBDD)
                        )
                    )
                    NavigationBarItem(
                        selected = currentScreen == Screen.MainTab.Insights,
                        onClick = { currentScreen = Screen.MainTab.Insights },
                        icon = { Icon(painterResource(R.drawable.fi_nav_insights), contentDescription = null) },
                        label = { Text("Insights") },
                        colors = NavigationBarItemDefaults.colors(
                            unselectedIconColor = Color(0xFF53695E),
                            unselectedTextColor = Color(0xFF53695E),
                            selectedIconColor = Color(0xFF304D38),
                            selectedTextColor = Color(0xFF304D38),
                            indicatorColor = Color(0xFFDCEBDD)
                        )
                    )
                    NavigationBarItem(
                        selected = currentScreen == Screen.MainTab.Shop,
                        onClick = { currentScreen = Screen.MainTab.Shop },
                        icon = { Icon(painterResource(R.drawable.fi_nav_shop), contentDescription = null) },
                        label = { Text("Shop") },
                        colors = NavigationBarItemDefaults.colors(
                            unselectedIconColor = Color(0xFF53695E),
                            unselectedTextColor = Color(0xFF53695E),
                            selectedIconColor = Color(0xFF304D38),
                            selectedTextColor = Color(0xFF304D38),
                            indicatorColor = Color(0xFFDCEBDD)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)) {
            val stateKey = when (currentScreen) {
                Screen.MainTab.Home -> "home"
                Screen.MainTab.History -> "history"
                Screen.MainTab.Insights -> "insights"
                Screen.MainTab.Shop -> "shop"
                Screen.FocusSession -> "durations"
                Screen.IslandBuilder -> "builder"
                Screen.DebugTools -> "tools"
                is Screen.FocusTimer -> "timer"
            }
            tabState.SaveableStateProvider(stateKey) {
                when (val screen = currentScreen) {
                    is Screen.MainTab.Home -> {
                        HomeScreen(
                            onStartFocus = {
                                currentScreen = activeSession?.let { Screen.FocusTimer(it.durationMinutes) }
                                    ?: Screen.FocusSession
                            },
                            onOpenBuilder = {
                                currentScreen = Screen.IslandBuilder
                            },
                            onOpenDebugTools = {
                                if (isDebug) currentScreen = Screen.DebugTools
                            },
                            sunlight = playerProfile?.sunlight ?: 0,
                            todayFocusMinutes = todayFocusMinutes,
                            dailyGoal = goalMinutes,
                            quickMinutes = lastMinutes,
                            onSettings = { settingsOpen = true },
                            onQuickStart = {
                                viewModel.startFocusSession(lastMinutes) { actual ->
                                    if (currentScreen == Screen.MainTab.Home) {
                                        currentScreen = Screen.FocusTimer(actual)
                                    }
                                }
                            },
                            lastResult = lastResult,
                            projects = projects,
                            inventoryIds = ownedIslandObjects.map { it.itemId }.toSet(),
                            onChooseProject = viewModel::chooseProject,
                            onShop = { currentScreen = Screen.MainTab.Shop },
                            totalFocusMinutes = playerProfile?.totalFocusMinutes ?: 0,
                            islandLevel = playerProfile?.islandLevel ?: 1,
                            lastAcknowledgedLevel = playerProfile?.lastAcknowledgedLevel ?: 1,
                            onAcknowledgeLevelUp = { level ->
                                viewModel.acknowledgeLevelUp(level)
                            },
                            activeSession = activeSession,
                            onResumeSession = { duration ->
                                currentScreen = Screen.FocusTimer(duration)
                            },
                            placedObjects = placedObjects
                        )
                    }
                    is Screen.MainTab.History -> {
                        FocusHistoryScreen(
                            sessions = recentFocusSessions,
                            onBack = {
                                currentScreen = Screen.MainTab.Home
                            },
                            onStartFocus = {
                                currentScreen = activeSession?.let { Screen.FocusTimer(it.durationMinutes) }
                                    ?: Screen.FocusSession
                            }
                        )
                    }
                    is Screen.MainTab.Insights -> {
                        FocusStatisticsScreen(
                            todayStats = todayFocusStats,
                            weeklyStats = weeklyFocusStats,
                            onBack = {
                                currentScreen = Screen.MainTab.Home
                            },
                            onStartFocus = {
                                currentScreen = activeSession?.let { Screen.FocusTimer(it.durationMinutes) }
                                    ?: Screen.FocusSession
                            }
                        )
                    }
                    is Screen.MainTab.Shop -> {
                        IslandShopScreen(
                            sunlight = playerProfile?.sunlight ?: 0,
                            ownedObjects = ownedIslandObjects,
                            onBuyItem = { itemId, onResult ->
                                viewModel.buyIslandItem(itemId, onResult)
                            },
                            onBack = {
                                currentScreen = Screen.MainTab.Home
                            },
                            onStartFocus = {
                                currentScreen = activeSession?.let { Screen.FocusTimer(it.durationMinutes) }
                                    ?: Screen.FocusSession
                            }
                        )
                    }
                    is Screen.FocusSession -> {
                        FocusSessionScreen(
                            onBack = {
                                currentScreen = Screen.MainTab.Home
                            },
                            initialMinutes = lastMinutes,
                            project = project,
                            goal = goalMinutes,
                            onGoal = viewModel::setDailyGoal,
                            onStartTimer = { minutes, intention ->
                                val running = activeSession
                                if (running != null) {
                                    currentScreen = Screen.FocusTimer(running.durationMinutes)
                                } else {
                                    viewModel.startFocusSession(minutes, intention) { actualMinutes ->
                                        if (currentScreen == Screen.FocusSession) {
                                            currentScreen = Screen.FocusTimer(actualMinutes)
                                        }
                                    }
                                }
                            }
                        )
                    }
                    is Screen.FocusTimer -> {
                        FocusTimerScreen(
                            durationMinutes = screen.durationMinutes,
                            onBack = {
                                currentScreen = Screen.FocusSession
                            },
                            viewModel = viewModel,
                            onHome = { currentScreen = Screen.MainTab.Home }
                        )
                    }
                    is Screen.IslandBuilder -> {
                        IslandBuilderScreen(
                            placedObjects = placedObjects,
                            inventoryObjects = inventoryObjects,
                            beaconPower = lighthouse.power,
                            rewards = projects.orEmpty().earnedProjects(),
                            islandLevel = playerProfile?.islandLevel ?: 1,
                            totalFocusMinutes = playerProfile?.totalFocusMinutes ?: 0,
                            onPlaceObject = { instanceId, x, y, onResult ->
                                viewModel.placeObject(instanceId, x, y, onResult)
                            },
                            onReturnToInventory = { instanceId, onResult ->
                                viewModel.returnToInventory(instanceId, onResult)
                            },
                            onBack = {
                                currentScreen = Screen.MainTab.Home
                            }
                        )
                    }
                    is Screen.DebugTools -> {
                        if (isDebug) DebugToolsScreen(
                            viewModel = remember { DebugToolsViewModel(database.focusIsleDao(), context) },
                            onBack = { currentScreen = Screen.MainTab.Home }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HomeScreen(
    onStartFocus: () -> Unit,
    onOpenBuilder: () -> Unit,
    onOpenDebugTools: () -> Unit,
    sunlight: Int,
    todayFocusMinutes: Int,
    totalFocusMinutes: Int,
    islandLevel: Int,
    lastAcknowledgedLevel: Int,
    onAcknowledgeLevelUp: (Int) -> Unit,
    activeSession: com.yug.focusisle.data.local.ActiveFocusSession?,
    onResumeSession: (Int) -> Unit,
    placedObjects: List<com.yug.focusisle.data.local.OwnedIslandObject>,
    dailyGoal: Int = 60,
    quickMinutes: Int = 25,
    onSettings: () -> Unit = {},
    onQuickStart: () -> Unit = {},
    lastResult: FocusSession? = null,
    projects: List<IslandProject>? = null,
    inventoryIds: Set<String> = emptySet(),
    onChooseProject: (String) -> Unit = {},
    onShop: () -> Unit = {}
) {
    val showLevelUpBanner = islandLevel > lastAcknowledgedLevel

    val context = LocalContext.current
    val debug = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    val debugGesture = if (debug) Modifier.pointerInput(Unit) {
        detectTapGestures(onLongPress = { onOpenDebugTools() })
    } else Modifier
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("FocusIsle", Modifier.weight(1f).then(debugGesture),
                style = MaterialTheme.typography.headlineMedium,
                color = Color(0xFF183F34), fontWeight = FontWeight.Bold)
            Surface(shape = RoundedCornerShape(22.dp), color = Color(0xFFFFEDBA)) {
                Text("☀  $sunlight", Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    color = Color(0xFF72460B), fontWeight = FontWeight.Bold)
            }
        }

        // Level-up celebration banner
        if (showLevelUpBanner) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFFFFE9B5)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "🎉 ISLAND LEVEL UP!",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF805C20)
                        )
                        Text(
                            text = "Your island is now Level $islandLevel! New environmental scenery unlocked.",
                            fontSize = 13.sp,
                            color = Color(0xFF304D38)
                        )
                    }
                    TextButton(onClick = { onAcknowledgeLevelUp(islandLevel) }) {
                        Text("Awesome! ✨", fontSize = 12.sp, color = Color(0xFF805C20), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Active session banner if exists
        if (activeSession != null) {
            Card(
                onClick = { onResumeSession(activeSession.durationMinutes) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFFFFE9B5)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (activeSession.status == "PAUSED") "PAUSED" else "ACTIVE SESSION",
                            fontSize = 12.sp,
                            color = Color(0xFF805C20),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${activeSession.intention ?: "Focus"} · ${activeSession.durationMinutes} min",
                            fontSize = 16.sp,
                            color = Color(0xFF304D38),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "⏱️", fontSize = 24.sp)
                }
            }
        }

        // Keep the square landscape independent of the available screen height.
        Box(Modifier.widthIn(max = 500.dp).fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = "Edit island", onClick = onOpenBuilder)) {
            val lighthouse = projects?.find { it.projectId == IslandProjectConfig.FIRST_LIGHT }
            IslandScene(placedObjects, islandLevel = islandLevel, beaconPower = lighthouse.power,
                rewards = projects.orEmpty().earnedProjects(), hasSeed = totalFocusMinutes > 0)
            lighthouse?.completedAt?.let { timestamp ->
                // A separate touch target leaves the builder grid and the rest of the map intact.
                PostcardButton(timestamp, Modifier.align(androidx.compose.ui.BiasAlignment(0.38f, 1f)))
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val summary = if (dailyGoal > 0) "$todayFocusMinutes / $dailyGoal min today"
                    else "$todayFocusMinutes min today"
                Text(summary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF183F34))
                if (dailyGoal > 0) {
                    LinearProgressIndicator(
                        progress = { (todayFocusMinutes.toFloat() / dailyGoal).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(), color = Color(0xFF24634E),
                        trackColor = Color(0xFFD6E5D7)
                    )
                    if (todayFocusMinutes >= dailyGoal) {
                        Text("Daily goal reached", color = Color(0xFF24634E), fontSize = 14.sp)
                    }
                }
            }
            TextButton(onClick = onOpenBuilder) { Text("Edit island", color = Color(0xFF24634E)) }
        }
        Button(onClick = onStartFocus,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(18.dp)) {
            Text(if (activeSession == null) "Start Focus" else "Open timer",
                fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }

        if (activeSession == null) {
            OutlinedButton(onClick = onQuickStart,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Quick start · $quickMinutes min")
            }
            if (lastResult != null) {
                TextButton(onClick = { onResumeSession(lastResult.durationMinutes) }) {
                    Text("View last result · +${lastResult.sunlightEarned} Sunlight")
                }
            }
        }
        projects?.let { rows ->
            ProjectBoard(rows, inventoryIds, activeSession != null, sunlight, onChooseProject, onShop)
        }
        TextButton(onClick = onSettings) { Text("Focus settings") }

        // Island Progress Card
        IslandProgressCard(
            totalFocusMinutes = totalFocusMinutes,
            islandLevel = islandLevel
        )

    }
}

@Preview(showBackground = true)
@Composable
fun FocusIslePreview() {

    FocusIsleTheme(darkTheme = false, dynamicColor = false) {
        HomeScreen(
            onStartFocus = {},
            onOpenBuilder = {},
            onOpenDebugTools = {},
            sunlight = 0,
            todayFocusMinutes = 0,
            totalFocusMinutes = 0,
            islandLevel = 1,
            lastAcknowledgedLevel = 1,
            onAcknowledgeLevelUp = {},
            activeSession = null,
            onResumeSession = {},
            placedObjects = emptyList()
        )
    }
}

@Composable
fun FocusHistoryScreen(
    sessions: List<FocusSession>,
    onBack: () -> Unit,
    onStartFocus: () -> Unit
) {
    val dateAndZone by androidx.compose.runtime.produceState(initialValue = LocalDate.now() to ZoneId.systemDefault()) {
        while (true) {
            val zone = ZoneId.systemDefault()
            value = LocalDate.now(zone) to zone
            kotlinx.coroutines.delay(60_000L)
        }
    }
    val (today, zoneId) = dateAndZone
    val yesterday = remember(today) { today.minusDays(1) }

    val groupedSessions = remember(sessions, zoneId) {
        sessions.groupBy { session ->
            Instant.ofEpochMilli(session.completedAt).atZone(zoneId).toLocalDate()
        }.toSortedMap(reverseOrder())
    }

    val timeFormatter = DateTimeFormatter.ofPattern(
        if (android.text.format.DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
    )
    val dateFormatter = remember { DateTimeFormatter.ofPattern("EEEE, MMMM d") }

    LazyColumn(Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start=18.dp, end=18.dp, top=16.dp, bottom=32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Focus history", style = MaterialTheme.typography.headlineMedium,
                color = Color(0xFF183F34), fontWeight = FontWeight.Bold)
        }
        if (sessions.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Your first session will appear here.", color = Color(0xFF50695D))
                    Button(onClick = onStartFocus) { Text("Start Focus") }
                }
            }
        }
        groupedSessions.forEach { (date, rows) ->
            item(key = "date_$date") {
                Text(when (date) {
                    today -> "Today"
                    yesterday -> "Yesterday"
                    else -> date.format(dateFormatter)
                }, fontWeight = FontWeight.SemiBold, color = Color(0xFF40634E),
                    modifier = Modifier.padding(top = 10.dp))
            }
            items(rows, key = { "session_${it.id}_${it.sessionId}" }) { session ->
                val time = Instant.ofEpochMilli(session.completedAt).atZone(zoneId).format(timeFormatter)
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = Color.White) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("${session.durationMinutes} min of focus", fontSize = 17.sp,
                                fontWeight = FontWeight.Bold, color = Color(0xFF183F34))
                            val detail = listOfNotNull(session.intention,
                                session.reflection?.let { "Progress: $it" }).joinToString(" · ")
                            if (detail.isNotEmpty()) {
                                Text(detail, fontSize = 14.sp, color = Color(0xFF24634E))
                            }
                            Text("Completed at $time", fontSize = 14.sp, color = Color(0xFF53685B))
                        }
                        Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFFFF0C3)) {
                            Text("☀ +${session.sunlightEarned}", Modifier.padding(10.dp),
                                color = Color(0xFF72460B), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
