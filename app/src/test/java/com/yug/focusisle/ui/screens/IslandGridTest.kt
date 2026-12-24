package com.yug.focusisle.ui.screens

import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.data.model.IslandItemCatalog
import org.junit.Assert.*
import org.junit.Test

class IslandGridTest {
    private val cottage = Piece("a", "Cottage", Illustration.Cottage, 2, 2, Cell(1, 1))
    private val palm = Piece("b", "Palm", Illustration.Palm, 1, 1)

    @Test fun mapsCatalogSizesAndArt() {
        val items = IslandItemCatalog.items.map {
            val piece = requireNotNull(OwnedIslandObject("id", it.itemId, 0L).asPiece())
            assertNull(piece.cell)
            assertEquals(it.width, piece.width)
            assertEquals(it.height, piece.height)
            piece.illustration
        }
        assertEquals(5, items.toSet().size)
    }

    @Test fun checksBothEdgesForEveryCell() {
        for (x in -1..8) for (y in -1..8) {
            assertEquals(x in 0..7 && y in 0..7, fits(emptyList(), palm, Cell(x,y)))
            assertEquals(x in 0..6 && y in 0..6, fits(emptyList(), cottage, Cell(x,y)))
        }
    }

    @Test fun sharedEdgesAreAllowedButOverlapIsRejected() {
        val placed = listOf(cottage)
        assertFalse(fits(placed, palm, Cell(2,2)))
        assertFalse(fits(placed, cottage.copy(id = "other"), Cell(0,0)))
        assertTrue(fits(placed, palm, Cell(3,1)))
        assertTrue(fits(placed, palm, Cell(2,3)))
    }

    @Test fun movingAnItemCanReUsePartOfItsFootprint() {
        val placed = listOf(cottage, palm.copy(cell = Cell(4,2)))
        assertTrue(fits(placed, cottage, Cell(2,1)))
        assertFalse(fits(placed, cottage, Cell(3,1)))
    }

    @Test fun nextFreeSpotWrapsAndSkipsOccupiedAndCurrentCells() {
        val origin = palm.copy(cell = Cell(0,0))
        val placed = listOf(origin, palm.copy(id = "second", cell = Cell(1,0)))
        assertEquals(2, nextFreeCell(placed, origin, 63))
        val full = (0..63).map { palm.copy(id = "item$it", cell = Cell(it % 8, it / 8)) }
        assertNull(nextFreeCell(full, palm, -1))
    }
}
