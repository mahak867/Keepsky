package app.keepsky.ui.keepsake

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import app.keepsky.core.i18n.tr
import app.keepsky.core.keepsake.PassFacts
import app.keepsky.ui.globe.planeShape
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// The keepsake pass, 1000 units wide, laid out as on the iPhone (KeepsakePass.swift). Its colours are paper and ink and
// don't follow the app's look, because the picture leaves the app.

const val PASS_ASPECT = 1000f / 1400f
private const val FOLD = 1034f

private val paperColor = Color(0xFFFBF6EC)
private val ink = Color(0xFF15171C)
private val soft = Color(0xFF6A6459)
private val blue = Color(0xFF1A4CA8)
private val rule = Color(0xFFDDD3C2)
private val foil = arrayOf(0f to Color(0xFFC9A87A), 0.22f to Color(0xFFFFF3DC), 0.4f to Color(0xFFE0C08F), 0.58f to Color(0xFFFFFAF0), 0.78f to Color(0xFFD3B07E), 1f to Color(0xFFFFF6E4))

/** Round corners, and a notch bitten out of each side at the fold. */
fun passOutline(width: Float, at: Offset = Offset.Zero): Path {
    val k = width / 1000
    val c = 92 * k
    val n = 27 * k
    val h = width / PASS_ASPECT
    val y = at.y + FOLD * k
    val l = at.x; val t = at.y; val r = at.x + width; val b = at.y + h
    return Path().apply {
        moveTo(l + c / 2, t)
        arcTo(Rect(r - c, t, r, t + c), 270f, 90f, false)
        arcTo(Rect(Offset(r, y), n), 270f, -180f, false)
        arcTo(Rect(r - c, b - c, r, b), 0f, 90f, false)
        arcTo(Rect(l, b - c, l + c, b), 90f, 90f, false)
        arcTo(Rect(Offset(l, y), n), 90f, -180f, false)
        arcTo(Rect(l, t, l + c, t + c), 180f, 90f, false)
        close()
    }
}

private fun foilTrail(k: Float) = Path().apply {
    moveTo(-20 * k, 356 * k)
    cubicTo(300 * k, 322 * k, 640 * k, 254 * k, 930 * k, 134 * k)
    lineTo(955 * k, 140 * k)
    cubicTo(700 * k, 292 * k, 370 * k, 376 * k, -20 * k, 420 * k)
    close()
}

/**
 * The pass, filling the width there is. [seat] is only for the owner's own screen, never for a picture that leaves it.
 * [lean] moves the light along the foil, from -1 to 1.
 */
fun DrawScope.drawPass(facts: PassFacts, letters: Letters, seat: String? = null, lean: Float = -0.15f) {
    val k = size.width / 1000
    val p = Paper(this, letters, k)
    clipPath(passOutline(size.width)) {
        drawRect(paperColor)
        clipRect(0f, 0f, size.width, 392 * k) {
            drawPlainSky(facts.light, Rect(Offset.Zero, Size(size.width, 392 * k)))
            val trail = foilTrail(k)
            for (i in 1..4) translate(0f, 4f * i * k) { drawPath(trail, Color(0xFF0A1C44), alpha = 0.08f) }
            drawPath(trail, Brush.linearGradient(*foil, start = Offset(0f, 420 * k), end = Offset(size.width, 100 * k)))
            clipPath(trail) {
                val slide = lean * 1.1f * size.width
                val w = size.width * 2
                drawRect(
                    Brush.linearGradient(
                        0.36f to Color.White.copy(alpha = 0f), 0.46f to Color.White.copy(alpha = 0.95f), 0.53f to Color(0xFFB98D52).copy(alpha = 0.7f), 0.6f to Color.White.copy(alpha = 0.8f), 0.7f to Color.White.copy(alpha = 0f),
                        start = Offset(slide - w / 4, 0f), end = Offset(slide + w * 3 / 4, 350 * k),
                    ),
                )
            }
            val number = if (facts.sample) tr("%@, sample", facts.number) else facts.number
            p.line("Keepsky", 62f, 90f, 40f, Color.White)
            p.line(number, 938f, 90f, 40f, Color.White, room = 620f, end = true)
        }

        end(p, facts.from, right = false)
        end(p, facts.to, right = true)
        translate(400 * k, 442 * k) { drawWay(facts.along, k) }

        drawRect(rule, p.at(62f, 722f), p.box(876f, 3f))
        p.line(facts.airline, 62f, 786f, 34f, soft, room = 876f)
        val cells = if (seat == null) facts.cells else facts.cells.take(3) + PassFacts.Cell(tr("Seat"), seat)
        val wide = (876f - 20f * (cells.size - 1)) / cells.size
        cells.forEachIndexed { i, c ->
            val x = 62f + i * (wide + 20f)
            p.line(c.name, x, 872f, 30f, soft, room = wide)
            p.line(c.value, x, 930f, 46f, ink, room = wide)
        }

        drawLine(
            Color(0xFFCBBFA9), p.at(64f, FOLD), p.at(936f, FOLD), 5 * k, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(1 * k, 17 * k)),
        )
        val room = if (facts.stamp == null) 876f else 610f
        p.line(facts.stub.name, 62f, 1118f, 34f, soft, room = room)
        p.line(facts.stub.value, 62f, 1222f, 100f, if (facts.stopped) Color(0xFFB82A2A) else ink, room = room, tracking = -2f, least = 0.45f)
        p.line(PassFacts.notice, 62f, 1306f, 30f, soft, room = room, least = 0.5f)
        facts.stamp?.let { drawStamp(p, it) }

        drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent, Color(0xFF5A4320).copy(alpha = 0.12f)), Offset.Zero, Offset(size.width, size.height)))
        val slide = lean * size.width
        drawRect(
            Brush.linearGradient(
                0.4f to Color.White.copy(alpha = 0f), 0.5f to Color.White.copy(alpha = 0.22f), 0.6f to Color.White.copy(alpha = 0f),
                start = Offset(slide - size.width / 2, 0f), end = Offset(slide + size.width * 1.5f, size.height),
            ),
        )
    }
    drawPath(passOutline(size.width), Color.White.copy(alpha = 0.5f), style = Stroke(2 * k))
}

private fun end(p: Paper, e: PassFacts.End, right: Boolean) {
    val x = if (right) 938f else 62f
    p.line(e.code, x, 540f, 128f, ink, room = 330f, end = right, tracking = -4f)
    p.line(e.city, x, 598f, 34f, soft, room = 420f, end = right)
    val w = p.line(e.time, x, 660f, 46f, ink, room = 250f, end = right)
    e.was?.let { p.line(it, if (right) x - w - 14f else x + w + 14f, 660f, 32f, soft, room = 160f, end = right, struck = true) }
}

/** A small arc between the codes, inked in as far as the flight has come. */
private fun DrawScope.drawWay(along: Double?, k: Float) {
    val a = Offset(6 * k, 112 * k)
    val b = Offset(194 * k, 112 * k)
    val c = Offset(100 * k, -90 * k)
    val way = Path().apply { moveTo(a.x, a.y); quadraticBezierTo(c.x, c.y, b.x, b.y) }
    drawPath(way, if (along == null) Color(0xFFB9AE9B) else blue, style = Stroke(5 * k, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1 * k, 13 * k))))
    if (along == null) return
    val u = along.toFloat()
    fun spot(u: Float) = a * ((1 - u) * (1 - u)) + c * (2 * u * (1 - u)) + b * (u * u)
    if (u > 0) drawPath(Path().apply { moveTo(a.x, a.y); for (i in 1..40) spot(u * i / 40).let { lineTo(it.x, it.y) } }, blue, style = Stroke(6 * k, cap = StrokeCap.Round))
    val here = spot(u)
    val step = spot((u + 0.02f).coerceAtMost(1f)) - spot((u - 0.02f).coerceAtLeast(0f))
    drawCircle(paperColor.copy(alpha = 0.85f), 28 * k, here)
    translate(here.x, here.y) { rotate((atan2(step.y, step.x) * 180 / PI).toFloat() + 90f, Offset.Zero) { drawPath(planeShape(2.5f * k), blue) } }
}

/** An inked postmark, a little uneven, as if pressed by hand. */
private fun DrawScope.drawStamp(p: Paper, stamp: PassFacts.Stamp) {
    val k = p.k
    val middle = p.at(808f, 1190f)
    val ink = blue.copy(alpha = 0.88f)
    rotate(-11f, middle) {
        drawCircle(ink, 119 * k, middle, style = Stroke(6 * k))
        drawCircle(ink, 107 * k, middle, style = Stroke(2.5f * k))
        p.line(tr("Arrived"), 808f, 1152f, 25f, ink, room = 150f, middle = true)
        p.line(stamp.code, 808f, 1214f, 72f, ink, room = 180f, middle = true)
        p.line(stamp.day, 808f, 1249f, 25f, ink, room = 160f, middle = true)
        for (i in 0 until 90) {
            val a = i * 2.4
            val r = (18 + (i * 53) % 108) * k
            drawCircle(paperColor, (1.6f + i % 4 * 1.1f) * k / 2, middle + Offset((cos(a) * r).toFloat(), (sin(a) * r).toFloat()), alpha = 0.75f)
        }
    }
}

/** The picture to share: the pass lying in the light of its own sky, without the seat. 1080 by 1350. */
fun passPicture(facts: PassFacts, letters: Letters): ImageBitmap = picture(1080, 1350, 3f) {
    drawPlainSky(facts.light, Rect(Offset.Zero, size))
    drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.17f), Color(0xFF050B1F).copy(alpha = 0.4f)), Offset(size.width * 0.28f, size.height * 0.1f), 1080f))
    val width = 828f
    val corner = Offset((size.width - width) / 2, (size.height - width / PASS_ASPECT) / 2)
    rotate(-3f) {
        val card = Rect(corner + Offset(10f, 40f), Size(width, width / PASS_ASPECT))
        for (i in -8..16) card.inflate(i * 4.5f).let { drawRoundRect(Color(0xFF04091A), it.topLeft, it.size, CornerRadius(40f + i * 4.5f), alpha = 0.026f) }
        translate(corner.x, corner.y) { inside(Size(width, width / PASS_ASPECT)) { drawPass(facts, letters) } }
    }
}

/** Draws as if the canvas were [box] large. */
private fun DrawScope.inside(box: Size, draw: DrawScope.() -> Unit) {
    val before = drawContext.size
    drawContext.size = box
    draw()
    drawContext.size = before
}
