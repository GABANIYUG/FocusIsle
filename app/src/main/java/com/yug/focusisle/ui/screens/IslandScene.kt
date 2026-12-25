package com.yug.focusisle.ui.screens

import com.yug.focusisle.data.local.OwnedIslandObject
import androidx.compose.animation.core.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.yug.focusisle.R
import com.yug.focusisle.data.model.IslandProjectConfig as Projects
import kotlin.math.sin
import kotlin.math.floor
import kotlin.math.roundToInt

private const val LAND = 0.72f
private const val MARGIN = 0.14f

internal fun DrawScope.paintSprite(
    atlas: ImageBitmap, art: Illustration, left: Float, top: Float, side: Float,
    opacity: Float = 1f
) {
    val w = atlas.width / 3
    val h = atlas.height / 2
    val dest = side.roundToInt().coerceAtLeast(1)
    drawImage(
        image = atlas,
        srcOffset = IntOffset((art.slot % 3) * w, (art.slot / 3) * h),
        srcSize = IntSize(w, h),
        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
        dstSize = IntSize(dest, dest),
        alpha = opacity,
        filterQuality = FilterQuality.Medium
    )
}

private val LocalAtlas = staticCompositionLocalOf<ImageBitmap?> { null }

@Composable
internal fun IslandArt(content: @Composable () -> Unit) {
    val sheet = ImageBitmap.imageResource(R.drawable.fi_objects)
    CompositionLocalProvider(LocalAtlas provides sheet, content = content)
}

@Composable
internal fun IslandThumb(art: Illustration, modifier: Modifier = Modifier) {
    val atlas = LocalAtlas.current ?: ImageBitmap.imageResource(R.drawable.fi_objects)
    Canvas(modifier.size(48.dp)) { paintSprite(atlas, art, 0f, 0f, size.minDimension) }
}

@Composable
internal fun IslandMap(
    items: List<Piece>,
    modifier: Modifier = Modifier,
    level: Int = 1,
    beaconPower: Float = 0f,
    selected: Piece? = null,
    moving: Boolean = false,
    candidate: Cell? = null,
    onSelect: ((Piece) -> Unit)? = null,
    onCell: ((Cell) -> Unit)? = null,
    rewards: Set<String> = emptySet(),
    hasSeed: Boolean = false
) {
    val atlas = LocalAtlas.current ?: ImageBitmap.imageResource(R.drawable.fi_objects)
    // Read the glint phase in draw only, so the rest of the screen stays idle.
    val phase = if (level >= 5 && com.yug.focusisle.LocalIslandMotion.current.animate && !moving) {
        rememberInfiniteTransition(label = "Sea").animateFloat(
            initialValue = 0f, targetValue = 6.2831855f,
            animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing)),
            label = "Glint position"
        )
    } else null
    val visible = items.filter { it.cell != null }.sortedBy { it.cell!!.y + it.height }
    // Keep the pointer handler stable during recomposition, while callbacks stay current.
    val tap = rememberUpdatedState<(Offset, Float) -> Unit> { pt, side ->
        val unit = side * LAND / 8f
        val pad = side * MARGIN
        if (moving) {
            val x = floor((pt.x-pad)/unit).toInt()
            val y = floor((pt.y-pad)/unit).toInt()
            if (x in 0..7 && y in 0..7) onCell?.invoke(Cell(x,y))
        } else {
            val hit = visible.asReversed().firstOrNull { obj ->
                val c = obj.cell!!
                val cx = pad + (c.x + obj.width/2f) * unit
                val bottom = pad + (c.y + obj.height) * unit
                val span = obj.illustration.scale * unit
                pt.x in (cx-span*0.47f)..(cx+span*0.47f) &&
                    pt.y in (bottom-span*0.94f)..bottom
            }
            if (hit != null) onSelect?.invoke(hit)
        }
    }
    val gestures = if (onSelect == null && onCell == null) Modifier else
        Modifier.pointerInput(Unit) {
            detectTapGestures { tap.value(it, size.width.toFloat()) }
        }
    Box(
        modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp))
            .then(gestures).semantics {
                contentDescription = buildString {
                    append("Island, level $level, ${visible.size} objects placed")
                    if (beaconPower >= 1f) append(", first ferry offshore")
                    if (Projects.GROVE in rewards) append(", palm grove")
                    else if (hasSeed) append(", keepsake palm")
                    if (Projects.COVE in rewards) append(", butterflies")
                    if (Projects.READING in rewards) append(", reading lights")
                }
            }
    ) {
        Image(painterResource(R.drawable.fi_coast), null,
            Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
        Canvas(Modifier.matchParentSize()) {
            val pad = size.width * MARGIN
            val step = size.width * LAND / 8f
            val end = pad + 8 * step
            fun point(x: Float, y: Float) = Offset(pad + step*x, pad + step*y)
            fun drawObject(item: Piece, c: Cell, alpha: Float) {
                val x = pad + (c.x + item.width/2f) * step
                val y = pad + (c.y + item.height) * step
                val span = step * item.illustration.scale
                drawOval(Color(0x43283D15), Offset(x - span*0.36f,y-span*0.17f),
                    Size(span*0.80f,span*0.20f), alpha=alpha)
                paintSprite(atlas, item.illustration, x-span/2f, y-span, span, alpha)
                if (!moving && (
                        (item.illustration == Illustration.Garden && Projects.COVE in rewards) ||
                        (item.illustration == Illustration.Library && Projects.READING in rewards)
                    )) {
                    projectDetail(item.illustration, x-span/2f, y-span, span)
                }
                if (item.illustration == Illustration.Lighthouse && beaconPower > 0f && !moving) {
                    // The lantern sits left of centre in slot four of fi_objects.
                    val lens = Offset(x - span*.115f, y - span*.78f)
                    val shore = if (x >= size.width/2f) size.width else 0f
                    beacon(lens, Offset(shore, lens.y + step*.35f), step*.58f, beaconPower)
                }
            }

            if (level >= 2) {
                // Low flowers along the shoreline leave every cell free.
                for ((cx,cy) in listOf(0.12f to 0.39f, 0.87f to 0.26f, 0.31f to 0.85f, 0.86f to 0.72f)) {
                    for (i in 0..4) {
                        val ox = (i%3-1)*step*0.13f
                        val oy = (i/3)*step*0.15f
                        val center = Offset(cx*size.width+ox, cy*size.height+oy)
                        drawCircle(Color(0x80296A46), step*0.104f, center+Offset(0f,step*0.04f))
                        drawCircle(if (i%2==0) Color(0xFFFF9168) else Color(0xFFFFFECE),
                            step*0.078f, center)
                        drawCircle(Color(0xFFFFCC55),step*0.03f,center)
                    }
                }
            }
            if (level >= 3) {
                // A walking trail between buildings. It stays under the grid and the artwork.
                val stops = visible.filter {
                    it.illustration == Illustration.Cottage || it.illustration == Illustration.Library ||
                        it.illustration == Illustration.Lighthouse
                }.map {
                    val c = it.cell!!
                    point(c.x + it.width * 0.5f, (c.y + it.height - 0.02f).coerceAtMost(7.7f))
                }.sortedBy { it.x }
                val route = if (stops.size >= 2) stops else
                    listOf(point(1f,5f), point(4f,4f), point(6.8f,2.5f))
                for ((start, finish) in route.zipWithNext()) {
                    val count = ((finish-start).getDistance() / (step * 0.28f)).roundToInt().coerceIn(1,40)
                    for (i in 0 until count) {
                        val f = i.toFloat()/count
                        val pos = start + (finish-start)*f +
                            Offset(step*0.12f*sin(f*6.283f),step*0.33f*sin(f*3.14159f))
                        val rad = step * (if (i%2 == 0) 0.135f else 0.118f)
                        drawCircle(Color(0x603E5024),rad,pos+Offset(0f,rad*0.29f))
                        drawCircle(if (i%2==0) Color(0xFFF3DBAA) else Color(0xFFECC592),rad,pos)
                    }
                }
            }
            // The lagoon is scenery and gives way if a player builds here.
            if (level >= 4 && visible.none {
                    val c = it.cell!!
                    c.x+it.width > 6 && c.y+it.height > 6
                }) {
                paintSprite(atlas, Illustration.Lagoon,pad+6*step,pad+6*step,step*1.92f)
            }
            projectShore(atlas, rewards, hasSeed,
                garden = visible.any { it.illustration == Illustration.Garden },
                library = visible.any { it.illustration == Illustration.Library })
            if (moving) {
                drawRect(Color(0x19FFFFFF), Offset(pad,pad), Size(step*8,step*8))
                for (i in 0..8) {
                    val a = pad + i*step
                    drawLine(Color(0xB0FFFFFF),Offset(a,pad),Offset(a,end),1.dp.toPx())
                    drawLine(Color(0xB0FFFFFF),Offset(pad,a),Offset(end,a),1.dp.toPx())
                }
            }
            for (obj in visible) {
                val c = obj.cell!!
                if (obj.id == selected?.id && !moving) {
                    drawRoundRect(Color(0xCFFFFFFF),point(c.x.toFloat(),c.y.toFloat()),
                        Size(step*obj.width,step*obj.height),CornerRadius(7.dp.toPx()),
                        style=Stroke(2.dp.toPx()))
                }
                drawObject(obj, c, if (moving && selected?.id == obj.id) 0.36f else 1f)
            }
            // Outside the grid. A stored lighthouse never removes the earned ferry.
            if (beaconPower >= 1f) ferry(Offset(size.width*.66f, size.height*.935f), size.width*.155f)
            if (moving && selected != null && candidate != null) {
                val ok = fits(items,selected,candidate)
                val target = point(candidate.x.toFloat(),candidate.y.toFloat())
                val area = Size(step*minOf(selected.width,8-candidate.x),
                    step*minOf(selected.height,8-candidate.y))
                drawRect(if (ok) Color(0x88FFFFFF) else Color(0xBBF78869),target,area)
                if (ok) drawObject(selected,candidate,0.84f)
                drawRect(if (ok) Color(0xFF194D36) else Color(0xFF8C2311),
                    target,area,style=Stroke(2.dp.toPx()))
            }
        }
        if (level >= 5) Canvas(Modifier.matchParentSize()) {
            for ((x,y) in listOf(0.065f to 0.30f, 0.91f to 0.95f, 0.07f to 0.81f,
                    0.63f to 0.033f, 0.32f to 0.95f, 0.97f to 0.48f)) {
                val p = Offset(size.width*x,size.height*y)
                val r = size.width * (0.007f + 0.004f*sin((phase?.value ?: 0f) + x*17f))
                drawLine(Color.White, p-Offset(r,0f),p+Offset(r,0f),1.dp.toPx())
                drawLine(Color.White, p-Offset(0f,r),p+Offset(0f,r),1.dp.toPx())
            }
        }
    }
}

@Composable
fun IslandScene(
    placedObjects: List<OwnedIslandObject>,
    islandLevel: Int = 1,
    isEditing: Boolean = false,
    selectedInventoryItem: OwnedIslandObject? = null,
    onCellClick: (Int, Int) -> Unit = { _, _ -> },
    onPlacedObjectClick: (OwnedIslandObject) -> Unit = {},
    beaconPower: Float = 0f,
    rewards: Set<String> = emptySet(),
    hasSeed: Boolean = false
) {
    IslandMap(
        items = placedObjects.mapNotNull { it.asPiece() },
        level = islandLevel,
        beaconPower = beaconPower,
        rewards = rewards,
        hasSeed = hasSeed,
        selected = selectedInventoryItem?.asPiece(),
        moving = isEditing && selectedInventoryItem != null,
        onSelect = if (!isEditing) null else { piece ->
            placedObjects.firstOrNull { it.instanceId == piece.id }?.let(onPlacedObjectClick)
        },
        onCell = if (isEditing) { cell -> onCellClick(cell.x, cell.y) } else null
    )
}
