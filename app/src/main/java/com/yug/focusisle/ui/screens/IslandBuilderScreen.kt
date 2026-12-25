package com.yug.focusisle.ui.screens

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
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.ui.components.IslandProgressCard
import kotlinx.coroutines.launch

private val ink = Color(0xFF183F34)
private val pine = Color(0xFF24634E)

@Composable
fun IslandBuilderScreen(
    placedObjects: List<OwnedIslandObject>,
    inventoryObjects: List<OwnedIslandObject>,
    islandLevel: Int = 1,
    totalFocusMinutes: Int = 0,
    onPlaceObject: (String, Int, Int, (Boolean) -> Unit) -> Unit,
    onReturnToInventory: (String, (Boolean) -> Unit) -> Unit,
    onBack: () -> Unit,
    beaconPower: Float = 0f,
    rewards: Set<String> = emptySet()
) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val animate = com.yug.focusisle.LocalIslandMotion.current.animate
    val placed = placedObjects.mapNotNull { it.asPiece() }
    val inventory = inventoryObjects.mapNotNull { it.asPiece() }
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    var moving by rememberSaveable { mutableStateOf(false) }
    var address by rememberSaveable { mutableIntStateOf(-1) }
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val piece = (placed + inventory).firstOrNull { it.id == selection }
    val target = if (address in 0..63) Cell(address % 8, address / 8) else null
    val canPlace = piece != null && target != null && fits(placed, piece, target)

    fun clear(text: String? = null) {
        selection = null
        moving = false
        address = -1
        message = text
    }

    fun select(item: Piece) {
        if (busy) return
        clear()
        selection = item.id
        moving = item.cell == null
        scope.launch {
            if (animate) scroll.animateScrollTo(0) else scroll.scrollTo(0)
        }
    }

    fun back() {
        if (!busy) {
            if (selection != null) clear() else onBack()
        }
    }
    if (!LocalInspectionMode.current) BackHandler { back() }

    IslandArt {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Island Builder", Modifier.weight(1f), color = ink,
                    fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 29.sp)
                TextButton(onClick = { back() }, enabled = !busy) {
                    Text(if (piece == null) "Done" else "Cancel", color = pine)
                }
            }
            Box(Modifier.widthIn(max = 500.dp).fillMaxWidth()) {
                IslandMap(
                    items = placed, level = islandLevel, selected = piece, beaconPower = beaconPower,
                    rewards = rewards, hasSeed = totalFocusMinutes > 0,
                    moving = moving && piece != null, candidate = target,
                    onSelect = { select(it) },
                    onCell = { cell ->
                        if (!busy) {
                            address = cell.y * 8 + cell.x
                            message = null
                        }
                    }
                )
            }

            message?.let {
                Text(it, color = ink, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (piece == null) {
                Text("Tap an object to move it, or choose one from your inventory.",
                    color = Color(0xFF50695D), modifier = Modifier.fillMaxWidth())
            } else {
                Surface(color = Color(0xFFE6F0E2), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("${piece.title}  ·  ${piece.width} × ${piece.height}",
                            fontWeight = FontWeight.Bold, color = ink)
                        if (moving) {
                            Text(
                                when {
                                    target == null -> "Tap the upper-left cell of a spot, or choose a free spot below."
                                    !canPlace -> "That spot is occupied or outside the island."
                                    else -> "Column ${target.x+1}, row ${target.y+1}. Ready to place."
                                },
                                color = if (target != null && !canPlace) Color(0xFF8C331D) else ink,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            )
                            val next = nextFreeCell(placed, piece, address)
                            TextButton(
                                onClick = { if (next != null) { address = next; message = null } },
                                enabled = next != null && !busy
                            ) { Text(if (next == null) "No other free spot" else "Next free spot", color = pine) }
                            Button(
                                onClick = {
                                    if (target != null && canPlace && !busy) {
                                        busy = true
                                        onPlaceObject(piece.id, target.x, target.y) { ok ->
                                            busy = false
                                            if (ok) clear("${piece.title} placed.")
                                            else message = "Couldn’t place this item. Try another spot."
                                        }
                                    }
                                },
                                enabled = canPlace && !busy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) { Text(if (busy) "Saving…" else "Place here") }
                        } else {
                            Button(onClick = { moving = true; address = -1 }, enabled = !busy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text("Move")
                            }
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                enabled = !busy,
                                onClick = {
                                    if (!busy) {
                                        busy = true
                                        onReturnToInventory(piece.id) { ok ->
                                            busy = false
                                            if (ok) clear("${piece.title} returned to inventory.")
                                            else message = "Couldn’t return this item. Try again."
                                        }
                                    }
                                }
                            ) { Text("Return to inventory") }
                        }
                        TextButton(onClick = { clear() }, enabled = !busy) {
                            Text("Cancel", color = pine)
                        }
                    }
                }
            }

            Text("Inventory  ·  ${inventory.size} available", Modifier.fillMaxWidth(),
                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = ink)
            if (inventory.isEmpty()) {
                Text("All items are placed. Visit the Shop to grow your collection.",
                    color = ink, modifier = Modifier.fillMaxWidth())
            } else {
                // One card per catalogue entry. Purchase count never increases the list height.
                for ((_, copies) in inventory.groupBy { it.illustration }) {
                    val item = copies.first()
                    Surface(
                        onClick = { select(item) },
                        enabled = !busy,
                        color = if (copies.any { it.id == selection }) Color(0xFFFFEDC0) else Color.White,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            IslandThumb(item.illustration)
                            Column(Modifier.weight(1f)) {
                                Text(item.title, fontWeight = FontWeight.Bold, color = ink)
                                Text("Place  ·  ${copies.size} available", color = pine, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
            // Provide an alternative to tapping the small objects on the map.
            if (placed.isNotEmpty()) {
                var showList by rememberSaveable { mutableStateOf(false) }
                OutlinedButton(onClick = { showList = !showList }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (showList) "Hide placed items" else "Manage placed items (${placed.size})")
                }
                if (showList) {
                    placed.forEach { item ->
                        val pos = item.cell!!
                        TextButton(onClick = { select(item) }, enabled = !busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("${item.title} · column ${pos.x + 1}, row ${pos.y + 1}", color = ink)
                        }
                    }
                }
            }
            IslandProgressCard(totalFocusMinutes, islandLevel)
        }
    }
}
