package com.yug.focusisle

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yug.focusisle.Screen.MainTab
import com.yug.focusisle.data.local.IslandProject
import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.data.model.IslandProjectConfig
import com.yug.focusisle.ui.components.IslandProgressCard
import com.yug.focusisle.ui.screens.HarbourPrint
import com.yug.focusisle.ui.screens.IslandScene
import com.yug.focusisle.ui.screens.ProjectPrint

private val ink = Color(0xFF183F34)
private val fern = Color(0xFF24634E)
private val mist = Color(0xFFE0EFDF)
private val journalPages = linkedMapOf<MainTab, String>(
    MainTab.Insights to "Week",
    MainTab.History to "History",
    MainTab.Postcards to "Postcards"
)

internal fun MainTab.isJournal() = this in journalPages

@Composable
internal fun IsleNavigation(
    current: MainTab, onFocus: () -> Unit, onHome: () -> Unit,
    onIsland: () -> Unit, onJournal: () -> Unit
) {
    val island = current == MainTab.Island || current == MainTab.Shop
    Surface(color = Color.White) {
        BoxWithConstraints(Modifier.fillMaxWidth().windowInsetsPadding(NavigationBarDefaults.windowInsets)) {
            val labels = maxWidth >= 232.dp * LocalDensity.current.fontScale && maxHeight >= 270.dp
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                @Composable
                fun RowScope.Destination(label: String, icon: Int, chosen: Boolean, action: () -> Unit) {
                    Column(Modifier.weight(1f).selectable(chosen, role = Role.Tab, onClick = action)
                        .heightIn(min = 52.dp).padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        Box(Modifier.widthIn(max = 56.dp).fillMaxWidth().height(32.dp)
                            .background(if (chosen) mist else Color.Transparent, RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center) {
                            Icon(painterResource(icon), if (labels) null else label, Modifier.size(23.dp),
                                tint = if (chosen) ink else Color(0xFF50665B))
                        }
                        if (labels) Text(label, fontSize = 12.sp, lineHeight = 16.sp, color = ink,
                            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium)
                    }
                }
                Destination("Home", R.drawable.fi_nav_home, current == MainTab.Home, onHome)
                Destination("Focus", R.drawable.fi_nav_focus, false, onFocus)
                Destination("Island", R.drawable.fi_nav_island, island, onIsland)
                Destination("Journal", R.drawable.fi_nav_journal, current.isJournal(), onJournal)
            }
        }
    }
}

@Composable
internal fun HomeProject(rows: List<IslandProject>, island: () -> Unit, postcards: () -> Unit) {
    val current = IslandProjectConfig.current(rows)
    val spec = current?.let { IslandProjectConfig.find(it.projectId) }
    val earned = rows.earnedProjects().size
    val complete = earned == IslandProjectConfig.projects.size
    Surface(modifier = Modifier.fillMaxWidth(), color = Color.White, shape = RoundedCornerShape(20.dp),
        onClick = if (complete) postcards else island) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (current != null && spec != null) {
                Text("${spec.title}  ·  ${current.minutes} / ${spec.goal} min",
                    color = ink, fontWeight = FontWeight.Bold)
                LinearProgressIndicator(progress = { current.minutes.toFloat() / spec.goal },
                    modifier = Modifier.fillMaxWidth(), color = fern, trackColor = mist)
                Text(spec.purpose, color = ink)
            } else {
                Text("$earned postcards collected", fontWeight = FontWeight.Bold, color = ink)
            }
            Text(when {
                complete -> "Open your postcard collection  ›"
                current == null -> "Choose your next project  ›"
                else -> "View island projects  ›"
            }, color = fern, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun IslandHub(
    placed: List<OwnedIslandObject>, level: Int, minutes: Int, sunlight: Int,
    rows: List<IslandProject>?, owned: Set<String>, sessionOpen: Boolean,
    choose: (String) -> Unit, onBuilder: () -> Unit, onShop: () -> Unit, onPostcards: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp).padding(top = 14.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("My island", Modifier.weight(1f), color = ink, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.headlineMedium)
            Text("☀  $sunlight", Modifier.background(Color(0xFFFFEDBA), RoundedCornerShape(18.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .semantics { contentDescription = "$sunlight Sunlight available" }, color = Color(0xFF72460B),
                fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onBuilder, modifier = Modifier.weight(1f).heightIn(min = 50.dp)) { Text("Builder") }
            OutlinedButton(onClick = onShop, modifier = Modifier.weight(1f).heightIn(min = 50.dp)) { Text("Shop") }
        }
        Box(Modifier.widthIn(max = 500.dp).fillMaxWidth()) {
            val light = rows?.find { it.projectId == IslandProjectConfig.FIRST_LIGHT }
            IslandScene(placed, islandLevel = level, beaconPower = light.power,
                rewards = rows.orEmpty().earnedProjects(), hasSeed = minutes > 0)
            light?.completedAt?.let {
                PostcardButton(it, Modifier.align(androidx.compose.ui.BiasAlignment(.38f, 1f)))
            }
        }
        if (rows != null) {
            ProjectBoard(rows, owned, sessionOpen, sunlight, choose, onShop)
            TextButton(onClick = onPostcards) { Text("Postcards in Journal") }
        }
        IslandProgressCard(totalFocusMinutes = minutes, islandLevel = level)
    }
}

@Composable
internal fun JournalPage(
    page: MainTab, navigate: (MainTab) -> Unit, settings: () -> Unit, content: @Composable () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            val compact = maxWidth < 302.dp * LocalDensity.current.fontScale || maxHeight < 400.dp
            var expanded by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                if (compact) {
                    Box(Modifier.weight(1f)) {
                        TextButton(onClick = { expanded = true }) {
                            Text("${journalPages.getValue(page)}  ▾",
                                Modifier.semantics { contentDescription = "Choose Journal page, ${journalPages.getValue(page)}" },
                                color = ink, fontWeight = FontWeight.Bold)
                        }
                        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                            journalPages.forEach { (target, label) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = {
                                    expanded = false
                                    navigate(target)
                                })
                            }
                        }
                    }
                } else {
                    journalPages.forEach { (target, label) ->
                        val chosen = page == target
                        Box(Modifier.weight(if (target == MainTab.Postcards) 1.3f else 1f)
                            .clip(RoundedCornerShape(18.dp)).background(if (chosen) fern else Color.Transparent)
                            .selectable(chosen, role = Role.Tab, onClick = { navigate(target) })
                            .heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = if (chosen) Color.White else ink,
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                IconButton(onClick = settings) {
                    Icon(painterResource(R.drawable.fi_nav_settings), "Settings", tint = ink)
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}

@Composable
internal fun PostcardShelf(rows: List<IslandProject>?, onIsland: () -> Unit) {
    if (rows == null) {
        Text("Loading postcards…", Modifier.padding(18.dp), color = ink)
        return
    }
    val byId = rows.associateBy { it.projectId }
    val specs = IslandProjectConfig.projects.sortedByDescending { byId[it.id]?.completedAt }
    val count = specs.count { byId[it.id]?.completedAt != null }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text("Postcards  ·  $count / ${specs.size}", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, color = ink)
            if (count == 0) Text("Finish an island project to receive your first postcard.", color = ink)
        }
        items(specs, key = { it.id }) { spec ->
            val row = byId[spec.id]
            val stamp = row?.completedAt
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
                color = if (stamp == null) mist else Color.White) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(spec.title, color = ink, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge)
                    if (stamp != null) {
                        if (spec.id == IslandProjectConfig.FIRST_LIGHT) HarbourPrint() else ProjectPrint(spec.id)
                        Text(postcardDate(stamp), color = fern)
                        PostcardButton(stamp, id = spec.id)
                    } else {
                        Text("${spec.goal - (row?.minutes ?: 0)} focus minutes left. ${spec.purpose}", color = ink)
                        OutlinedButton(onClick = onIsland, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("View projects")
                        }
                    }
                }
            }
        }
    }
}
