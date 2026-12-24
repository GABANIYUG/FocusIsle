package com.yug.focusisle.debug

import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.ui.screens.IslandBuilderScreen
import com.yug.focusisle.ui.theme.FocusIsleTheme

// Android Studio preview only. No access to either Room database.
@Preview(name = "Level 5 builder", widthDp = 360, heightDp = 730)
@Preview(name = "Short screen and large text", widthDp = 320, heightDp = 480, fontScale = 1.35f)
@Composable
fun IslandPreview() {
    var pieces by remember {
        mutableStateOf(listOf(
            OwnedIslandObject("a", "library", 0L, 1, 1),
            OwnedIslandObject("b", "lighthouse", 0L, 6, 1),
            OwnedIslandObject("c", "cottage", 0L, 3, 3),
            OwnedIslandObject("d", "garden", 0L, 5, 4),
            OwnedIslandObject("e", "tree", 0L, 1, 5),
            OwnedIslandObject("f", "tree", 0L, 4, 6),
            OwnedIslandObject("g", "tree", 0L),
            OwnedIslandObject("h", "tree", 0L),
            OwnedIslandObject("i", "garden", 0L)
        ))
    }
    fun relocate(id: String, x: Int?, y: Int?) {
        pieces = pieces.map { if (it.instanceId == id) it.copy(gridX = x, gridY = y) else it }
    }
    FocusIsleTheme(darkTheme = false, dynamicColor = false) {
        Surface(color = Color(0xFFF7F5EC)) {
            IslandBuilderScreen(
                placedObjects = pieces.filter { it.gridX != null },
                inventoryObjects = pieces.filter { it.gridX == null },
                islandLevel = 5, totalFocusMinutes = 1500,
                onPlaceObject = { id, x, y, done ->
                    relocate(id, x, y)
                    done(true)
                },
                onReturnToInventory = { id, done ->
                    relocate(id, null, null)
                    done(true)
                },
                onBack = {}
            )
        }
    }
}
