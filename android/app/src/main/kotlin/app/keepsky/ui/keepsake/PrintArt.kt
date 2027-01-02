package app.keepsky.ui.keepsake

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.keepsake.Print
import app.keepsky.core.keepsake.PrintPoint
import app.keepsky.core.keepsake.PrintSky
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// A flight's print, drawn as on the iPhone (KeepskyPrintView.swift).

/** The shapes a print comes in, in units; pictures are three pixels to a unit. [art] is where the trail goes, as shares. */
enum class PrintFormat(val width: Int, val height: Int, val art: Rect) {
    Card(360, 450, Rect(0.1f, 0.1f, 0.9f, 0.56f)),
    /** A phone's lock screen, clear of the clock. */
    Wallpaper(390, 844, Rect(0.1f, 0.36f, 0.9f, 0.62f)),
    /** A tile in the collection. */
    Tile(360, 450, Rect(0.1f, 0.12f, 0.9f, 0.72f));

    val aspect: Float get() = width.toFloat() / height
}

private fun rgb(hex: Int) = Color(0xFF000000 or hex.toLong())
private val PrintSky.paint: Color get() = rgb(color)
private val PrintSky.mark: Color get() = rgb(ink)

private fun Print.skyAt(share: Double): PrintSky = samples[(share * samples.size).toInt().coerceIn(0, samples.lastIndex)].sky

/** [progress] draws the trail from departure (0) to arrival (1); [seal] stamps the number on. */
fun DrawScope.drawPrint(print: Print, format: PrintFormat, letters: Letters, miles: Boolean, progress: Float = 1f, seal: Float = 1f) {
    val k = size.width / format.width
    val p = Paper(this, letters, k)
    drawPaintedSky(print)
    for (s in print.stars) drawCircle(Color.White, s.size.toFloat() * k / 2, Offset((size.width * s.x).toFloat(), (size.height * s.y * 0.8).toFloat()), alpha = s.brightness.toFloat())
    val a = format.art
    drawTrail(print, fit(print.points, Rect(a.left * size.width, a.top * size.height, a.right * size.width, a.bottom * size.height)), k, progress)
    when (format) {
        PrintFormat.Card -> mat(p, print, 0f, 315f, 360f, 135f, 0f, miles, seal)
        PrintFormat.Wallpaper -> mat(p, print, 20f, 844f * 0.9f - 122f, 350f, 122f, 22f, miles, seal)
        PrintFormat.Tile -> {
            val mat = rgb(PrintSky.MAT)
            drawRect(Brush.verticalGradient(listOf(mat.copy(alpha = 0f), mat.copy(alpha = 0.9f)), startY = 355 * k, endY = size.height), p.at(0f, 355f), p.box(360f, 95f))
            p.line("${print.fromCode} \u2192 ${print.toCode}", 22f, 426f, 32f, Color.White, room = 210f)
            p.line("No. ${Print.sealLabel(print.sealNumber)}", 338f, 426f, 17f, Color.White.copy(alpha = 0.8f), room = 100f, end = true)
        }
    }
    if (print.sample) p.line(tr("SAMPLE"), size.width / k - 16f, if (format == PrintFormat.Wallpaper) 270f else 26f, if (format == PrintFormat.Tile) 18f else 11f, print.landingSky.mark, end = true, tracking = 1f)
}

/** The sky along the way, from left to right, deeper towards the top like looking up from the window. */
private fun DrawScope.drawPaintedSky(print: Print) {
    val stops = Array(print.samples.size) { it / (print.samples.size - 1f) to print.samples[it].sky.paint }
    drawRect(Brush.horizontalGradient(*stops))
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.28f), Color.Black.copy(alpha = 0f), Color.Black.copy(alpha = 0.08f))))
}

private fun fit(points: List<PrintPoint>, into: Rect): List<Offset> {
    val left = points.minOf { it.x }; val right = points.maxOf { it.x }
    val top = points.minOf { it.y }; val bottom = points.maxOf { it.y }
    val s = min(into.width / max(right - left, 1e-6), into.height / max(bottom - top, 1e-6))
    return points.map { Offset((into.center.x + (it.x - (left + right) / 2) * s).toFloat(), (into.center.y + (it.y - (top + bottom) / 2) * s).toFloat()) }
}

private fun DrawScope.drawTrail(print: Print, points: List<Offset>, k: Float, progress: Float) {
    val shown = progress.coerceIn(0f, 1f).toDouble()
    // The part drawn so far, ending exactly at [shown].
    val drawn = ArrayList<Pair<Offset, Double>>()
    for (i in points.indices) {
        val here = print.shares[i]
        if (here <= shown) { drawn += points[i] to here; continue }
        if (i > 0) {
            val before = print.shares[i - 1]
            val f = ((shown - before) / (here - before)).toFloat()
            drawn += points[i - 1] + (points[i] - points[i - 1]) * f to shown
        }
        break
    }
    val first = points.first()
    if (drawn.size > 1) {
        val from = min(first.x, points.last().x)
        val to = max(first.x, points.last().x) + 0.01f
        val centre = Path().apply { drawn.forEachIndexed { i, (p, _) -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        // Widest and softest at the departure end, where the trail is oldest.
        for (i in 1..7) drawPath(
            centre, Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.055f), Color.White.copy(alpha = 0.014f)), from, to),
            style = Stroke((4 + i * 3.6f) * k, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // Two strokes that sit close behind the plane, drift apart and fade towards departure.
        val n = print.samples.size - 1f
        val fading = Brush.horizontalGradient(*Array(print.samples.size) { val t = it / n; t to print.samples[it].sky.mark.copy(alpha = 0.3f + 0.65f * t) }, startX = from, endX = to)
        for (side in listOf(-0.5f, 0.5f)) {
            val line = Path()
            drawn.forEachIndexed { i, (p, share) ->
                val d = drawn[min(drawn.lastIndex, i + 1)].first - drawn[max(0, i - 1)].first
                val len = max(hypot(d.x, d.y), 0.0001f)
                val off = side * (7 - 4.5f * share.toFloat()) * k
                val q = Offset(p.x - d.y / len * off, p.y + d.x / len * off)
                if (i == 0) line.moveTo(q.x, q.y) else line.lineTo(q.x, q.y)
            }
            drawPath(line, fading, style = Stroke(2.4f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        for (share in print.loops) {
            val i = print.shares.indexOfFirst { it >= share }
            if (share > shown || i < 1) continue
            val d = points[i] - points[i - 1]
            val len = max(hypot(d.x, d.y), 0.0001f)
            val r = 6.5f * k
            drawCircle(print.skyAt(share).mark.copy(alpha = 0.85f), r, points[i] + Offset(d.y / len * r, -d.x / len * r), style = Stroke(1.4f * k))
        }
    }
    // A ring where it started, a dot where it ended, and the plane's light while it is drawing.
    drawCircle(print.skyAt(0.0).mark.copy(alpha = 0.8f), 3.6f * k, first, style = Stroke(1.4f * k))
    val head = drawn.last().first
    if (shown >= 1) {
        val end = if (print.diverted) Color(0xFFFFB547) else print.landingSky.mark
        drawCircle(end.copy(alpha = 0.18f), 9 * k, head)
        drawCircle(end, 4.5f * k, head)
    } else drawCircle(Color.White, 2.5f * k, head)
}

/** The caption: route, number, date, distance, time, what it earned, and the numbered seal. */
private fun mat(p: Paper, print: Print, left: Float, top: Float, w: Float, h: Float, corner: Float, miles: Boolean, seal: Float) {
    with(p.scope) {
        drawRoundRect(rgb(PrintSky.MAT), p.at(left, top), p.box(w, h), CornerRadius(corner * p.k))
        val x = left + 16
        val soft = Color.White.copy(alpha = 0.78f)
        p.line("${print.fromCode} \u2192 ${print.toCode}", x, top + 40, 30f, Color.White, room = w - 108)
        p.line("${print.number} · ${Fmt.dayYear(print.date, print.zone)}", x, top + 60, 12f, soft, room = w - 108, plain = true)
        p.line("${Fmt.distance(print.distanceKm, miles)} · ${Fmt.duration(print.block)}", x, top + 77, 12f, soft, room = w - 108, plain = true)
        // Every trait gets its room, however long its name is in this language.
        val names = print.traits.map { it.title }
        val gaps = 5f * (names.size - 1)
        val widths = names.map { p.wide(it, 9.5f) + 14 }
        val squeeze = min(1f, (w - 32 - gaps) / max(1f, widths.sum()))
        var at = x
        names.forEachIndexed { i, name ->
            val room = widths[i] * squeeze
            drawRoundRect(Color.White.copy(alpha = 0.13f), p.at(at, top + 90), p.box(room, 18f), CornerRadius(9 * p.k))
            p.line(name, at + room / 2, top + 102.5f, 9.5f * min(1f, squeeze * 1.02f), Color.White, room = room - 8, middle = true)
            at += room + 5
        }
        if (seal > 0.2f) {
            val middle = p.at(left + w - 46, top + 46)
            rotate(-8f, middle) {
                scale(seal, seal, middle) {
                    drawCircle(Color.White.copy(alpha = 0.85f), 29.2f * p.k, middle, style = Stroke(1.5f * p.k))
                    drawCircle(Color.White.copy(alpha = 0.35f), 25.6f * p.k, middle, style = Stroke(0.8f * p.k))
                    val c = left + w - 46
                    p.line("No.", c, top + 36, 8f, Color.White, middle = true)
                    p.line(Print.sealLabel(print.sealNumber), c, top + 51, 15f, Color.White, middle = true)
                    p.line(print.sealCode, c, top + 61, 7.5f, Color.White.copy(alpha = 0.7f), middle = true, tracking = 0.6f)
                }
            }
        }
    }
}

fun printPicture(print: Print, format: PrintFormat, letters: Letters, miles: Boolean): ImageBitmap =
    picture(format.width * 3, format.height * 3, 3f) { drawPrint(print, format, letters, miles) }
