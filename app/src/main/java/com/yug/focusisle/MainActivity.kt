package com.yug.focusisle

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.core.view.WindowCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextAlign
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
import com.yug.focusisle.data.repository.FocusIsleRepository
import com.yug.focusisle.notification.FocusIsleNotificationHelper
import com.yug.focusisle.ui.components.ExactAlarmSettingCard
import com.yug.focusisle.ui.components.IslandProgressCard
import com.yug.focusisle.ui.components.NotificationPermissionPromptDialog
import com.yug.focusisle.ui.components.NotificationSettingCard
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
        currentScreen = if (currentScreen is Screen.FocusTimer) Screen.FocusSession else Screen.MainTab.Home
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
                            onStartTimer = { minutes ->
                                val running = activeSession
                                if (running != null) {
                                    currentScreen = Screen.FocusTimer(running.durationMinutes)
                                } else {
                                    viewModel.startFocusSession(minutes) { actualMinutes ->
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
                            viewModel = viewModel
                        )
                    }
                    is Screen.IslandBuilder -> {
                        IslandBuilderScreen(
                            placedObjects = placedObjects,
                            inventoryObjects = inventoryObjects,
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
    placedObjects: List<com.yug.focusisle.data.local.OwnedIslandObject>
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
                            text = "ACTIVE SESSION",
                            fontSize = 12.sp,
                            color = Color(0xFF805C20),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${activeSession.durationMinutes} min session in progress",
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
            IslandScene(placedObjects, islandLevel = islandLevel)
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("$todayFocusMinutes min today", Modifier.weight(1f), fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold, color = Color(0xFF183F34))
            TextButton(onClick = onOpenBuilder) { Text("Edit island", color = Color(0xFF24634E)) }
        }
        Button(onClick = onStartFocus,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(18.dp)) {
            Text(if (activeSession == null) "Start Focus" else "Open timer",
                fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }

        // Island Progress Card
        IslandProgressCard(
            totalFocusMinutes = totalFocusMinutes,
            islandLevel = islandLevel
        )

    }
}

@Composable
fun FocusSessionScreen(
    onBack: () -> Unit,
    onStartTimer: (Int) -> Unit
) {

    var selectedMinutes by rememberSaveable {
        mutableIntStateOf(25)
    }

    var showNotificationDialog by rememberSaveable { mutableStateOf(false) }

    var permissionRevision by remember { mutableIntStateOf(0) }
    if (showNotificationDialog) {
        NotificationPermissionPromptDialog(
            onDismiss = { showNotificationDialog = false },
            onPermissionResult = { permissionRevision++ }
        )
    }
    // The button is measured first. The content above it always has its own scroll viewport.
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp).padding(top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            TextButton(onClick = onBack) { Text("Back to island") }
            Text("Choose your focus time", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, color = Color(0xFF183F34))
            Text("Every focused minute helps your island grow.", color = Color(0xFF50695D))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = if (maxWidth >= 320.dp * LocalDensity.current.fontScale) 4 else 2
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (options in listOf(15,25,45,60).chunked(columns)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (option in options) {
                                val chosen = selectedMinutes == option
                                Surface(
                                    onClick = { selectedMinutes = option },
                                    modifier = Modifier.weight(1f).heightIn(min = 50.dp)
                                        .semantics { selected = chosen },
                                    color = if (chosen) Color(0xFF24634E) else Color.White,
                                    shape = RoundedCornerShape(15.dp)
                                ) {
                                    Box(Modifier.padding(6.dp), contentAlignment = Alignment.Center) {
                                        Text("$option min", fontWeight = FontWeight.SemiBold,
                                            textAlign = TextAlign.Center, fontSize = 15.sp,
                                            color = if (chosen) Color.White else Color(0xFF183F34))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Surface(color = Color(0xFFE1EEDF), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$selectedMinutes min", style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold, color = Color(0xFF183F34))
                    Text("Earn ${selectedMinutes / 5} Sunlight on completion",
                        textAlign = TextAlign.Center, color = Color(0xFF355A44))
                }
            }
            androidx.compose.runtime.key(permissionRevision) {
                NotificationSettingCard(onRequestPermission = { showNotificationDialog = true })
            }
            ExactAlarmSettingCard()
        }
        Button(
            onClick = { onStartTimer(selectedMinutes) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)
                .heightIn(min = 56.dp),
            shape = RoundedCornerShape(18.dp)
        ) { Text("Begin Focus", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun FocusTimerScreen(
    durationMinutes: Int,
    onBack: () -> Unit,
    viewModel: FocusIsleViewModel
) {
    val remainingMillis by viewModel.remainingMillis.collectAsState()
    val isRunning by viewModel.isRunning.collectAsState()
    val isPaused by viewModel.isPaused.collectAsState()
    val initialized by viewModel.isInitialized.collectAsState()
    val completed by viewModel.completedSession.collectAsState()
    val isComplete = completed != null

    // Begin Focus owns the start action. A restored destination only observes the timer.
    val displaySeconds = (remainingMillis.coerceAtLeast(0L) + 999L) / 1_000L
    val minutes = displaySeconds / 60L
    val seconds = displaySeconds % 60L
    val timerText = if (isComplete || isPaused || isRunning) "%02d:%02d".format(minutes, seconds) else "—"

    Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp).padding(top = 6.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
        ) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.align(Alignment.Start)
            ) {
                Text("← Back to durations")
            }

            Text(
                text = "YOUR FOCUS SESSION",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF58735C)
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFFDCEBDD)
                )
            ) {

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 34.dp),

                    horizontalAlignment = Alignment.CenterHorizontally
                ) {

                    Text(
                        text = "🌱",
                        fontSize = 45.sp
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = timerText,
                        modifier = Modifier,
                        fontSize = (52f / LocalDensity.current.fontScale.coerceAtLeast(1.15f)).sp,
                        maxLines = 1,
                        lineHeight = 64.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF304D38)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = when {
                            isComplete ->
                                "Session completed! +${completed?.sunlightEarned} Sunlight earned."

                            isRunning ->
                                "Stay focused. Your island is growing."

                            isPaused -> "Session paused."
                            !initialized -> "Restoring your $durationMinutes min timer…"
                            else -> "No active session."
                        },
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        color = Color(0xFF58735C)
                    )
                }
            }

            Button(
                onClick = {
                    when {
                        isRunning -> viewModel.pauseFocusSession()
                        isPaused -> viewModel.resumeFocusSession()
                        else -> onBack()
                    }
                },

                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp),

                shape = RoundedCornerShape(18.dp),

                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF486B52)
                )
            ) {

                Text(
                    text = when {
                        isRunning -> "Pause"
                        isPaused -> "Resume"
                        else -> "Choose Another Session"
                    },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedButton(
                onClick = { viewModel.resetFocusSession { onBack() } },
                enabled = isRunning || isPaused,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),

                shape = RoundedCornerShape(18.dp)
            ) {
                Text("Reset Timer")
            }

            Text(
                text = "One task. One moment. Full focus.",
                fontSize = 13.sp,
                color = Color.Gray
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
