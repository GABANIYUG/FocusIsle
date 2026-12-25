package com.yug.focusisle.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yug.focusisle.R
import com.yug.focusisle.data.model.IslandProjectConfig as Projects

private fun DrawScope.butterfly(p: Offset, r: Float, angle: Float, color: Color) {
    rotate(angle, pivot = p) {
        for (sign in listOf(-1f, 1f)) {
            val wing = p + Offset(sign * r * .5f, -.22f * r)
            drawCircle(Color(0xFF35355B), r * .55f, wing)
            drawCircle(color, r * .43f, wing)
            drawCircle(Color.White, r * .12f, wing + Offset(0f, -.18f * r))
            drawCircle(Color(0xFF393951), r * .34f, p + Offset(sign * r * .36f, r * .44f))
            drawCircle(color, r * .23f, p + Offset(sign * r * .36f, r * .44f))
        }
        drawLine(Color(0xFF282039), p - Offset(0f, .7f*r), p + Offset(0f, .64f*r), r*.22f)
    }
}

private fun DrawScope.lamp(p: Offset, r: Float) {
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF6A0), Color(0xD9FFB12D),
        Color(0x00FFB12D)), center = p, radius = r), r, p)
    drawCircle(Color(0xFFFFFAD5), .19f*r, p)
}

// Offsets are relative to the bounding box of each sprite in fi_objects.
internal fun DrawScope.projectDetail(art: Illustration, left: Float, top: Float, side: Float) {
    fun at(x: Float, y: Float) = Offset(left + x*side, top + y*side)
    when (art) {
        Illustration.Library -> {
            lamp(at(.43f,.35f), side*.16f)
            lamp(at(.17f,.59f), side*.13f)
            lamp(at(.80f,.59f), side*.14f)
        }
        Illustration.Garden -> {
            butterfly(at(.22f,.21f), side*.10f, -24f, Color(0xFF60DAFF))
            butterfly(at(.76f,.10f), side*.12f, 22f, Color(0xFFFFAF43))
        }
        else -> Unit
    }
}

private fun DrawScope.grove(atlas: ImageBitmap, base: Offset, span: Float, grown: Boolean) {
    fun palm(dx: Float, dy: Float, scale: Float) {
        val s = scale*span
        val foot = base + Offset(dx*span, dy*span)
        drawOval(Color(0x50325021), foot - Offset(.29f*s,.12f*s), Size(.66f*s,.17f*s))
        paintSprite(atlas, Illustration.Palm, foot.x-s*.5f, foot.y-s, s)
    }
    if (grown) {
        palm(-.20f,-.10f,.64f)
        palm(.16f,-.08f,.85f)
    }
    palm(-.04f,.04f,.56f)
}

// All three rewards are decorative. Stored buildings keep a shoreline version of the effect.
internal fun DrawScope.projectShore(
    atlas: ImageBitmap, rewards: Set<String>, hasSeed: Boolean, garden: Boolean, library: Boolean
) {
    val w = size.width
    if (hasSeed || Projects.GROVE in rewards) {
        grove(atlas, Offset(w*.103f, w*.72f), w*.132f, Projects.GROVE in rewards)
    }
    if (Projects.COVE in rewards && !garden) {
        projectDetail(Illustration.Garden, w*.745f, w*.205f, w*.167f)
    }
    if (Projects.READING in rewards && !library) {
        for (i in 0..2) {
            val foot = Offset(w*(.35f+.047f*i), w*(.89f-.011f*(i%2)))
            val head = foot - Offset(0f, w*.041f)
            drawLine(Color(0xFF67352B), foot, head, w*.006f)
            drawCircle(Color(0xFF65352B), w*.014f, head)
            lamp(head, w*.035f)
        }
    }
}

@Composable
internal fun ProjectPrint(id: String) {
    val atlas = ImageBitmap.imageResource(R.drawable.fi_objects)
    val night = id == Projects.READING
    val description = when (id) {
        Projects.READING -> "A library with golden windows under a crescent moon"
        Projects.COVE -> "Blue and orange butterflies above the garden"
        else -> "Three palms on a sandy beach at sunrise"
    }
    Canvas(Modifier.fillMaxWidth().aspectRatio(1.72f).clip(RoundedCornerShape(14.dp))
        .semantics { contentDescription = description }) {
        val w = size.width
        val h = size.height
        fun at(x: Float, y: Float) = Offset(w*x, h*y)
        val sky = when (id) {
            Projects.READING -> listOf(Color(0xFF102747), Color(0xFF604E87), Color(0xFFFEAD82))
            Projects.COVE -> listOf(Color(0xFF6CCDE0), Color(0xFFFFF8CB), Color(0xFFFFD987))
            else -> listOf(Color(0xFFF98F7A), Color(0xFFFFCB90), Color(0xFFFFF2AB))
        }
        drawRect(Brush.verticalGradient(sky, endY = h*.64f))
        if (night) {
            repeat(32) { i ->
                drawCircle(Color(0xDEFFF9DF), w*(.001f + i%3*.0009f),
                    at(.02f+(i*19%96)/100f, .04f+(i*13%46)/100f))
            }
            drawCircle(Color(0xFFFFF8D7), .067f*w, at(.77f,.26f))
            drawCircle(Color(0xFF383B67), .060f*w, at(.795f,.225f))
        } else {
            drawCircle(Color(0xFFFFFBD2), .096f*w, at(.735f,.43f))
            repeat(5) { i ->
                drawOval(Color(0x80FFFFFF), at(.11f*i-.09f,.25f-.035f*(i%2)), Size(.2f*w,.08f*h))
            }
        }
        val sea = if (night) listOf(Color(0xFF625585), Color(0xFF112D4E))
            else listOf(Color(0xFF4CBBC6),Color(0xFF077682))
        drawRect(Brush.verticalGradient(sea, startY = .58f*h), at(0f,.58f), Size(w,.42f*h))
        repeat(30) { i ->
            val p = at((i*17%98)/100f,.60f+(i*13%39)/100f)
            drawLine(Color(0x6682F4F6),p,p+Offset(.052f*w,0f),.004f*w)
        }
        repeat(12) { i ->
            val p = at(.68f+(i*7%5)*.014f, .61f+i*.032f)
            drawLine(Color(0xB3FFE0A1), p, p+Offset(.086f*w,0f), .007f*w)
        }
        drawOval(if (night) Color(0xFF28394F) else Color(0xFFFFD18A), at(-.30f,.67f), Size(.98f*w,.43f*h))
        drawOval(if (night) Color(0xFF294E48) else Color(0xFF8DBB4D), at(-.29f,.63f), Size(.92f*w,.35f*h))
        if (id == Projects.GROVE) {
            grove(atlas, at(.31f,.82f), w*.45f, true)
        } else {
            val art = if (night) Illustration.Library else Illustration.Garden
            paintSprite(atlas, art, w*.092f, h*.095f, w*.44f)
            projectDetail(art, w*.092f, h*.095f, w*.44f)
            if (!night) butterfly(at(.625f,.405f), .033f*w, -31f, Color(0xFFE29AFF))
        }
    }
}
