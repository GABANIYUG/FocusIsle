package com.yug.focusisle.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yug.focusisle.R

// Coordinates use a 100-unit wide hull. Both the map and postcard show the same vessel.
internal fun DrawScope.ferry(center: Offset, width: Float) {
    val u = width / 100f
    fun p(x: Int, y: Int) = center + Offset((x - 50) * u, (y - 34) * u)
    fun panel(x: Int, y: Int, w: Int, h: Int, color: Color) {
        drawRoundRect(color, p(x,y), Size(w*u,h*u), CornerRadius(2*u,2*u))
    }
    val ink = Color(0xFF17394A)
    val cream = Color(0xFFFFF4D1)
    val vermilion = Color(0xFFE15839)
    drawOval(Color(0x6610374A), p(4,54), Size(94*u,10*u))
    for (i in 0..2) {
        drawLine(Color(0xC7D8FAF3), p(-10 + i*6,53+i*5), p(18+i*13,53+i*5), 2*u)
    }
    panel(63,2,2,21,ink)
    drawPath(Path().apply { moveTo(p(64,3).x,p(64,3).y)
        lineTo(p(45,8).x,p(45,8).y)
        lineTo(p(64,12).x,p(64,12).y)
        close()
    }, vermilion)
    panel(24,11,11,22,ink)
    panel(23,12,13,7,vermilion)
    panel(39,20,36,15,cream)
    panel(36,17,42,5,ink)
    for (x in 43..67 step 8) panel(x,24,5,6,ink)
    panel(12,32,74,16,cream)
    panel(10,31,78,4,vermilion)
    for (x in 17..77 step 10) panel(x,37,7,7,ink)
    val hull = Path().apply {
        moveTo(p(1,46).x,p(1,46).y)
        lineTo(p(99,43).x,p(99,43).y)
        lineTo(p(86,59).x,p(86,59).y)
        lineTo(p(13,59).x,p(13,59).y)
        close()
    }
    drawPath(hull, ink)
    drawLine(vermilion,p(12,57),p(87,57),4*u)
    for (x in 24..80 step 14) drawCircle(Color(0xFFFFCC65),2*u,p(x,51))
    drawLine(cream,p(53,62),p(97,62),2*u,cap=StrokeCap.Round)
}

internal fun DrawScope.beacon(origin: Offset, end: Offset, radius: Float, power: Float) {
    if (power <= 0f) return
    val ray = Path().apply {
        moveTo(origin.x, origin.y)
        lineTo(end.x, end.y - radius)
        lineTo(end.x, end.y + radius)
        close()
    }
    drawPath(ray, Brush.linearGradient(
        listOf(Color(0xFFFFF49B), Color(0x00FFF2A6)), start = origin, end = end
    ), alpha = power * 0.84f)
    drawCircle(Brush.radialGradient(
        listOf(Color(0xFFFFFDD5), Color(0xD9FFBE41), Color.Transparent),
        center = origin, radius = radius
    ), radius, origin, alpha = power)
    drawCircle(Color(0xFFFFFADB), radius * 0.19f, origin, alpha = power)
}

@Composable
internal fun HarbourPrint() {
    val atlas = ImageBitmap.imageResource(R.drawable.fi_objects)
    Canvas(Modifier.fillMaxWidth().aspectRatio(1.72f).clip(RoundedCornerShape(14.dp))
        .semantics { contentDescription = "A red ferry reaches the lighthouse at sunset" }) {
        val w = size.width
        val h = size.height
        fun p(x: Float, y: Float) = Offset(w*x,h*y)
        drawRect(Brush.verticalGradient(listOf(Color(0xFF214462), Color(0xFF9D7994),
            Color(0xFFFFAE80), Color(0xFFFFE3A4)), endY = h*.67f))
        drawCircle(Color(0xFFFFE6A4),w*.085f,p(.68f,.53f))
        repeat(17) { i ->
            drawCircle(Color(0xB3FFFAD1), w*(.0012f+i%3*.0008f),
                p(.04f+(i*37%91)/100f, .045f+(i*17%29)/100f))
        }
        for (i in 0..4) {
            drawOval(Color(0xFF685D77),p(.35f+i*.16f,.56f-(i%3)*.036f),Size(.34f*w,.25f*h))
        }
        drawRect(Brush.verticalGradient(listOf(Color(0xFF468C94),Color(0xFF0E405B)),
            startY=h*.61f),p(0f,.61f),Size(w,h*.39f))
        repeat(26) { i ->
            val x = (i*13%96)/100f
            val y = .635f+(i*7%34)/100f
            drawLine(Color(0x6686CFC4),p(x,y),p(x+.045f,y),w*.004f,cap=StrokeCap.Round)
        }
        repeat(12) { i ->
            val x = .60f+(i*3%8)*.012f
            val y = .62f+i*.028f
            drawLine(Color(0xB3FFCF82),p(x,y),p(x+.13f-i*.006f,y),w*.005f,cap=StrokeCap.Round)
        }
        drawOval(Color(0xFF1F3946),p(-.26f,.57f),Size(.77f*w,.24f*h))
        drawOval(Color(0xFF467060),p(-.19f,.54f),Size(.63f*w,.18f*h))
        paintSprite(atlas, Illustration.Lighthouse,.055f*w,.09f*h,.37f*w)
        beacon(p(.20f,.23f),p(.94f,.42f),w*.125f,1f)
        ferry(p(.716f,.795f),w*.23f)
    }
}
