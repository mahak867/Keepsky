package app.keepsky.ui.friends

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.keepsky.core.friends.CompareTrails
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.geo.GlobeCamera
import app.keepsky.core.geo.GlobeView
import app.keepsky.core.model.Coord
import app.keepsky.ui.globe.drawLand
import app.keepsky.ui.globe.planeShape
import app.keepsky.ui.theme.LocalReduceMotion
import kotlin.math.ceil

/** The Earth between the trails, as on the iPhone and the web: from above the Indian Ocean. */
private val above = Coord(16.0, 68.0)

/**
 * The comparison's picture: each person's distance wound around one Earth, a full turn for once around the equator.
 * The planes fly their trails when it comes up. Silent, since the figures under it say the same.
 */
@Composable
fun Orbits(mineKm: Int, theirsKm: Int, mine: Color, theirs: Color, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    val trails = remember(mineKm, theirsKm) { CompareTrails.make(listOf(mineKm, theirsKm).map { it / GeoMath.EARTH_CIRCUMFERENCE_KM }) }
    val flown = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(trails, reduce) {
        if (reduce) { flown.snapTo(1f); return@LaunchedEffect }
        flown.snapTo(0f)
        flown.animateTo(1f, tween(1700, easing = FastOutSlowInEasing))
    }
    val colours = listOf(mine, theirs)
    Box(modifier.fillMaxWidth().aspectRatio((CompareTrails.WIDTH / CompareTrails.HEIGHT).toFloat()).clearAndSetSemantics {}) {
        Canvas(Modifier.fillMaxSize()) { drawTrails(trails, colours, flown.value, front = false) }
        // A layer of its own, so the coastlines are drawn once and not again for every step of the planes.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) { drawEarth() }
        Canvas(Modifier.fillMaxSize()) { drawTrails(trails, colours, flown.value, front = true) }
    }
}

private fun DrawScope.drawTrails(trails: List<CompareTrails.Trail>, colours: List<Color>, flown: Float, front: Boolean) {
    val unit = size.width / CompareTrails.WIDTH.toFloat()
    val middle = Offset(CompareTrails.centre.x.toFloat(), CompareTrails.centre.y.toFloat())
    fun at(d: CompareTrails.Dot) = Offset(d.x.toFloat(), d.y.toFloat())
    scale(unit, unit, Offset.Zero) {
        rotate(CompareTrails.TILT.toFloat(), middle) {
            trails.forEachIndexed { who, trail ->
                val color = colours[who]
                val shown = ceil(trail.bits.size * flown).toInt().coerceIn(1, trail.bits.size)
                for (i in 0 until shown) {
                    val b = trail.bits[i]
                    if (b.isFront == front) drawLine(color, at(b.from), at(b.to), (b.width * 1.4).toFloat(), StrokeCap.Round)
                }
                val last = trail.bits[shown - 1]
                if (last.isFront != front) return@forEachIndexed
                val nose = at(last.to)
                translate(nose.x, nose.y) {
                    rotate(last.heading.toFloat() + 90f, Offset.Zero) {
                        val plane = planeShape(1.75f)
                        drawPath(plane, Color(0xFF0B1220), style = Stroke(7f, join = StrokeJoin.Round))
                        drawPath(plane, color)
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawEarth() {
    val r = CompareTrails.EARTH.toFloat() * size.width / CompareTrails.WIDTH.toFloat()
    val middle = Offset(size.width / 2, size.height / 2)
    val light = middle + Offset(-r * 0.3f, -r * 0.46f)
    val disc = Path().apply { addOval(Rect(middle, r)) }
    drawPath(disc, Brush.radialGradient(0f to Color(0xFF5F9FD6), 0.45f to Color(0xFF1D5792), 1f to Color(0xFF081A33), center = light, radius = r * 1.6f))
    clipPath(disc) {
        drawLand(GlobeView(GlobeCamera(above, 1.0), r * 2, r * 2, middle.x, middle.y))
        val night = Color(0xFF020816)
        drawPath(disc, Brush.radialGradient(0.35f to night.copy(alpha = 0f), 1f to night.copy(alpha = 0.82f), center = light, radius = r * 1.68f))
    }
}
