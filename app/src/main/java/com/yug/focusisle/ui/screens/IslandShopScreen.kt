package com.yug.focusisle.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.data.model.IslandItemDefinition
import com.yug.focusisle.data.model.IslandItemCatalog

@Composable
fun IslandShopScreen(
    sunlight: Int,
    ownedObjects: List<OwnedIslandObject>,
    onBuyItem: (String, (Boolean) -> Unit) -> Unit,
    onBack: () -> Unit,
    onStartFocus: () -> Unit
) {
    var selectedItemForPurchase by remember { mutableStateOf<IslandItemDefinition?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    val catalogItems = IslandItemCatalog.items

    val ownedCounts = remember(ownedObjects) {
        ownedObjects.groupingBy { it.itemId }.eachCount()
    }

    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val animate = com.yug.focusisle.LocalIslandMotion.current.animate
    LaunchedEffect(feedbackMessage) {
        if (feedbackMessage != null) {
            if (animate) list.animateScrollToItem(0) else list.scrollToItem(0)
        }
    }
    IslandArt {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "shop_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Back to island")
                    }
                    Text("Island shop", style = MaterialTheme.typography.headlineMedium,
                        color = Color(0xFF183F34), fontWeight = FontWeight.Bold)
                    Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFFFEDBA)) {
                        Text("☀  $sunlight Sunlight", Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            color = Color(0xFF72460B), fontWeight = FontWeight.Bold)
                    }
                    Text("New items go to your Builder inventory.", color = Color(0xFF50695D))
                }
            }
            feedbackMessage?.let { msg ->
                item(key = "shop_result") {
                    Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFFDCEBDD)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(msg, color = Color(0xFF183F34))
                            TextButton(onClick = { feedbackMessage = null }) { Text("Dismiss") }
                        }
                    }
                }
            }
            items(catalogItems, key = { it.itemId }) { definition ->
                val count = ownedCounts[definition.itemId] ?: 0
                IslandShopCard(
                    definition, sunlight, count, definition.isUnique && count > 0,
                    sunlight >= definition.cost
                ) {
                    if (!isProcessing) {
                        feedbackMessage = null
                        selectedItemForPurchase = definition
                    }
                }
            }
            item(key = "shop_focus") {
                OutlinedButton(onClick = onStartFocus,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Focus to earn Sunlight")
                }
            }
        }
    }

    selectedItemForPurchase?.let { item ->
        AlertDialog(
            onDismissRequest = { if (!isProcessing) selectedItemForPurchase = null },
            containerColor = Color(0xFFF7F5EC),
            title = {
                Text(
                    text = "Acquire ${item.name}?",
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF304D38)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = item.description, color = Color(0xFF58735C))
                    Text(
                        text = "Cost: ${item.cost} ☀️",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF805C20)
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isProcessing,
                    onClick = {
                        if (isProcessing) return@Button
                        isProcessing = true
                        onBuyItem(item.itemId) { success ->
                            isProcessing = false
                            selectedItemForPurchase = null
                            feedbackMessage = if (success) {
                                "Successfully acquired ${item.name}! 🎉"
                            } else {
                                "Purchase failed. Insufficient Sunlight or already owned."
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF486B52))
                ) {
                    Text(if (isProcessing) "Processing..." else "Confirm Purchase")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isProcessing,
                    onClick = { selectedItemForPurchase = null }
                ) {
                    Text("Cancel", color = Color(0xFF425C50))
                }
            }
        )
    }
}

@Composable
fun IslandShopCard(
    item: IslandItemDefinition,
    sunlight: Int,
    ownedCount: Int,
    isUniqueOwned: Boolean,
    canAfford: Boolean,
    onBuyClick: () -> Unit
) {
    Surface(shape = RoundedCornerShape(20.dp), color = Color.White) {
        Column(Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFFF0F6EC)) {
                    IslandThumb(illustrationFor(item.itemId), Modifier.size(64.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(item.name, color = Color(0xFF183F34), fontSize = 18.sp,
                        fontWeight = FontWeight.Bold)
                    Text("${item.category}  ·  ${item.width} × ${item.height}",
                        fontSize = 14.sp, color = Color(0xFF50695D))
                }
            }
            Text(item.description, color = Color(0xFF455E52), fontSize = 15.sp)
            val quantity = if (item.isUnique || ownedCount == 0) "" else "  ·  $ownedCount owned"
            Text("☀  ${item.cost} Sunlight$quantity", color = Color(0xFF72460B),
                fontWeight = FontWeight.SemiBold)
            when {
                isUniqueOwned -> Text("✓ Owned", color = Color(0xFF24634E), fontWeight = FontWeight.Bold)
                !canAfford -> Text("Need ${item.cost - sunlight} more Sunlight",
                    color = Color(0xFF7A4B14), fontWeight = FontWeight.SemiBold)
                else -> Button(onClick = onBuyClick, shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Buy ${item.name}")
                }
            }
        }
    }
}
