package com.yug.focusisle.ui.screens

import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.data.model.IslandItemCatalog

// The sizes below apply only to illustrations. The supplied footprint controls placement.
internal enum class Illustration(val slot: Int, val scale: Float) {
    Palm(0, 1.66f), Cottage(1, 2.32f), Garden(2, 2.10f),
    Library(3, 2.35f), Lighthouse(4, 2.03f), Lagoon(5, 1.92f)
}
internal fun illustrationFor(id: String): Illustration = when (id) {
    "garden" -> Illustration.Garden
    "library" -> Illustration.Library
    "cottage" -> Illustration.Cottage
    "lighthouse" -> Illustration.Lighthouse
    else -> Illustration.Palm
}

internal fun OwnedIslandObject.asPiece(): Piece? {
    val item = IslandItemCatalog.getItem(itemId) ?: return null
    return Piece(instanceId, item.name, illustrationFor(itemId), item.width, item.height,
        if (gridX == null || gridY == null) null else Cell(gridX, gridY))
}

internal data class Cell(val x: Int, val y: Int)
internal data class Piece(
    val id: String,
    val title: String,
    val illustration: Illustration,
    val width: Int,
    val height: Int,
    val cell: Cell? = null
)

// Preview feedback only. The app's Room transaction must still approve a change.
internal fun fits(items: List<Piece>, piece: Piece, p: Cell): Boolean {
    if (piece.width !in 1..8 || piece.height !in 1..8 ||
        p.x !in 0..(8-piece.width) || p.y !in 0..(8-piece.height)) return false
    return items.none { other ->
        val q = other.cell
        q != null && piece.id != other.id &&
            p.x < q.x + other.width && q.x < p.x + piece.width &&
            p.y < q.y + other.height && q.y < p.y + piece.height
    }
}

internal fun nextFreeCell(placed: List<Piece>, piece: Piece, address: Int): Int? =
    (1..64).asSequence().map { (address + it) % 64 }.firstOrNull {
        val cell = Cell(it % 8, it / 8)
        cell != piece.cell && fits(placed, piece, cell)
    }
