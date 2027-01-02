package app.keepsky.ui.detail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.weather.MapWeather
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Space
import app.keepsky.ui.travel.rememberLook
import java.time.Instant
import kotlin.math.floor
import kotlin.math.sin

/** The weather where the plane stands, or where it is going. Null for a made-up flight, which never borrows real weather. */
@Composable
internal fun rememberMapWeather(f: Flight, now: Instant): MapWeather? {
    val airport = MapWeather.airport(f, now).takeIf { !f.isSample } ?: return null
    return MapWeather.over(airport, rememberLook(airport, now)?.weather, now)
}

/** Rain, snow or fog between you and the map. It only draws, and only moves while it is [seen]: the map underneath keeps every touch. */
@Composable
internal fun MapWeatherPane(w: MapWeather, seen: Boolean, modifier: Modifier = Modifier) {
    val still = LocalReduceMotion.current || w.kind == MapWeather.Kind.Fog
    var seconds by remember { mutableFloatStateOf(0f) }
    // Goes on from where it was when the map is seen again.
    if (!still && seen) LaunchedEffect(w.kind) {
        val start = withFrameNanos { it } - (seconds * 1e9).toLong()
        while (true) withFrameNanos { seconds = ((it - start) / 1e9).toFloat() }
    }
    Canvas(modifier.clipToBounds().clearAndSetSemantics { }) {
        when (w.kind) {
            MapWeather.Kind.Rain -> rain(w.amount.toFloat(), seconds)
            MapWeather.Kind.Snow -> snow(w.amount.toFloat(), seconds)
            MapWeather.Kind.Fog -> drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.38f))))
        }
    }
}

// Each drop's own numbers come from its place in the list, so nothing has to be kept.
private fun part(i: Int, k: Double): Float { val v = sin((i + 1) * k) * 43_758.5453; return (v - floor(v)).toFloat() }

private fun DrawScope.rain(amount: Float, s: Float) {
    drawRect(Color(0xFF0B1220).copy(alpha = 0.12f + 0.14f * amount))
    for (i in 0 until (50 + 170 * amount).toInt()) {
        val x = part(i, 12.9898); val y = part(i, 78.233); val near = 0.35f + 0.65f * part(i, 37.719)
        val long = (10 + 18 * near).dp.toPx()
        val fall = (y + s * (0.55f + 0.75f * near)) % 1f
        val at = Offset(x * (size.width + long) - fall * long * 0.9f, fall * (size.height + long * 2) - long)
        drawLine(Color(0xFFCFE2FF).copy(alpha = 0.16f + 0.3f * near), at, at + Offset(-long * 0.16f, long), (0.8f + near).dp.toPx(), StrokeCap.Round)
    }
}

private fun DrawScope.snow(amount: Float, s: Float) {
    drawRect(Color.White.copy(alpha = 0.1f * amount))
    for (i in 0 until (60 + 130 * amount).toInt()) {
        val a = part(i, 12.9898); val b = part(i, 78.233); val near = 0.35f + 0.65f * part(i, 37.719)
        val y = (b + s * 0.055f * (0.5f + near)) % 1f
        val x = a + sin(s * (0.4f + b) + a * 40) * 0.018f
        drawCircle(Color.White.copy(alpha = 0.4f + 0.5f * near), (0.8f + 2f * near * near).dp.toPx(), Offset(x * size.width, y * (size.height + 12.dp.toPx()) - 6.dp.toPx()))
    }
}

/** What the weather is, where and how fresh. A tap takes it off the map, or brings it back. */
@Composable
internal fun MapWeatherChip(w: MapWeather, now: Instant, hidden: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) = Row(
    modifier.clip(Corner.pill).background(Color(0xD9141417)).border(1.dp, Color(0x33FFFFFF), Corner.pill)
        .clickable(onClickLabel = tr(if (hidden) "Show the weather on the map" else "Take the weather off the map"), role = Role.Button, onClick = onToggle)
        .semantics(mergeDescendants = true) {}.padding(horizontal = 14.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(when (w.kind) { MapWeather.Kind.Rain -> Icons.Rounded.WaterDrop; MapWeather.Kind.Snow -> Icons.Rounded.AcUnit; MapWeather.Kind.Fog -> Icons.Rounded.Cloud }, null, Modifier.size(18.dp), tint = Color(0xFF8BB7F0))
    Column(Modifier.weight(1f, fill = false)) {
        Text(w.words, style = MaterialTheme.typography.labelLarge, color = Color.White)
        w.observed?.let { Text(tr("Reported %@", Fmt.ago(it, now)), style = MaterialTheme.typography.labelSmall, color = Color(0xFFB9BEC8)) }
    }
    Icon(if (hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, null, Modifier.size(18.dp), tint = Color.White)
}
