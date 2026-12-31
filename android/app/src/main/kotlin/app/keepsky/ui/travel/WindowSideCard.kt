package app.keepsky.ui.travel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.travel.SunSide
import app.keepsky.ui.detail.Facts
import app.keepsky.ui.globe.planeShape
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import java.time.Duration

/** Which side of the cabin gets the sun, and when it rises or sets, to pick a seat for the view or the shade. */
@Composable
fun WindowSideCard(f: Flight, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    val plan = remember(f) { SunSide.plan(f) }
    // Two ends with no known place give no route to work with.
    if (plan.sunnyMinutes + plan.darkMinutes == 0) return
    KeepskyCard(modifier) {
        SectionTitle(tr("Window side"))
        Text(plan.headline, style = Keepsky.type.figure, color = c.ink)
        if (plan.sunnyMinutes > 0) {
            SunnyPlane(plan)
            fun span(minutes: Int) = Fmt.duration(Duration.ofMinutes(minutes.toLong()))
            Facts(listOf(tr("Sun on the left (A seats)") to span(plan.leftMinutes), tr("Sun on the right") to span(plan.rightMinutes)))
        }
        for (e in plan.events.take(3)) Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.s)) {
            Icon(if (e.sunrise) Icons.Rounded.WbSunny else Icons.Rounded.WbTwilight, null, Modifier.padding(top = 1.dp).size(18.dp), tint = c.warn)
            Text(SunSide.eventText(e, FlightClock.takeoff(f)), style = MaterialTheme.typography.bodyMedium, color = c.ink)
        }
        SunSide.seatText(f, plan)?.let { Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = c.route) }
        Text(tr("Worked out from the great-circle route and the sun's position. The real route can differ a little."), style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}

private val sun = Color(0xFFFFC56B)

/** The plane from above, nose up, with light from each side as strong as that side's share of the sun. The figures under it say the same. */
@Composable
private fun SunnyPlane(plan: SunSide.Plan) {
    val c = Keepsky.colors
    val whole = plan.sunnyMinutes.toFloat()
    val sides = listOf(plan.leftMinutes / whole, plan.rightMinutes / whole)
    val ground = if (c.isDark) c.ground else c.raised
    Canvas(Modifier.fillMaxWidth().height(148.dp).clip(Corner.inner).background(ground).clearAndSetSemantics { }) {
        sides.forEachIndexed { i, share ->
            if (share < 0.02f) return@forEachIndexed
            val from = Offset(if (i == 0) 0f else size.width, size.height / 2)
            drawRect(Brush.radialGradient(listOf(sun.copy(alpha = 0.25f + 0.55f * share), sun.copy(alpha = 0f)), from, size.width * (0.22f + 0.36f * share)))
        }
        val unit = size.height / 26f
        translate(size.width / 2, size.height / 2) {
            // Each half is lit as brightly as its side.
            val dim = if (c.isDark) Color(0xFF4A4D57) else Color(0xFF7C8798)
            fun lit(share: Float) = androidx.compose.ui.graphics.lerp(dim, if (c.isDark) Color(0xFFFFE9C8) else Color(0xFFFFF6E6), share)
            drawPath(planeShape(unit), Brush.horizontalGradient(listOf(lit(sides[0]), lit((sides[0] + sides[1]) / 3), lit(sides[1])), -10 * unit, 10 * unit))
        }
    }
}
