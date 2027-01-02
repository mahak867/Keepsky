package app.keepsky.ui.flights

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.travel.ConnectionPlan
import app.keepsky.ui.kit.AirlineTile
import app.keepsky.ui.kit.Countdown
import app.keepsky.ui.kit.FlightPill
import app.keepsky.ui.kit.GateTile
import app.keepsky.ui.kit.LATE_MINUTES
import app.keepsky.ui.kit.RollingText
import app.keepsky.ui.kit.RouteArc
import app.keepsky.ui.kit.SampleBadge
import app.keepsky.ui.kit.SideOrUnder
import app.keepsky.ui.kit.arrivalOffset
import app.keepsky.ui.kit.clock
import app.keepsky.ui.kit.spokenFlight
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.KeepskyColors
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.LocalColors
import app.keepsky.ui.theme.LocalLook
import app.keepsky.ui.theme.Space
import app.keepsky.ui.theme.hero
import app.keepsky.ui.travel.ConnectionRow
import java.time.Instant

/** Keeps the status readable where the card's light is brightest. */
private val backed = Modifier.clip(Corner.pill).background(Color.Black.copy(alpha = 0.35f))
private val night = listOf(Color(0xFF10294F), Color(0xFF1A3F8A), Color(0xFF2E5CB8))
/** On the whole blue of the light look, grey and pale blue words need to be paler. */
private val onBlue = KeepskyColors.Dark.copy(muted = Color(0xFFD5DEEC), route = Color(0xFFCFE1FB), sky = Color(0xFFCFE1FB), warn = Color(0xFFFFD6AC), ok = Color(0xFFA9EBC8), bad = Color(0xFFFFC2C2))

/** The flight that matters now, readable from across the gate: where, how long, which gate. White on dark in both themes. */
@Composable
fun NextUpCard(f: Flight, now: Instant, onOpen: () -> Unit, modifier: Modifier = Modifier, connection: ConnectionPlan? = null) {
    CompositionLocalProvider(LocalColors provides if (LocalLook.current) KeepskyColors.Dark else onBlue) {
        val c = Keepsky.colors
        val big = LocalDensity.current.fontScale >= 1.25f
        Column(
            modifier.fillMaxWidth().hero(night)
                .clickable(role = Role.Button, onClickLabel = tr("Open flight"), onClick = onOpen)
                .semantics(mergeDescendants = true) { contentDescription = spokenFlight(f, now) }
                .padding(Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            if (big) {
                Heading(f)
                FlightPill(f, now, backed)
            } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Heading(f, Modifier.weight(1f))
                FlightPill(f, now, backed)
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    Text(f.departure.airport.code, style = Keepsky.type.code, color = c.ink, maxLines = 1)
                    val spot = FlightClock.position(f, now)
                    RouteArc(FlightClock.gateProgress(f, now).toFloat(), c.route, Color.White, Modifier.weight(1f), hollow = FlightClock.phase(f, now) == FlightPhase.EnRoute && !spot.isLive)
                    Text((f.divertedTo ?: f.arrival.airport).code, style = Keepsky.type.code, color = c.ink, maxLines = 1)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    End(f.departure, null, Modifier.weight(1f), Alignment.Start)
                    End(f.arrival, arrivalOffset(f), Modifier.weight(1f), Alignment.End)
                }
            }
            val gate = gateNow(f, now)
            SideOrUnder(gate?.let { { GateTile(it.gate.orEmpty(), it.terminal) } }) { Next(f, now) }
            if (connection != null) ConnectionRow(connection)
        }
    }
}

/** The end of the flight whose gate you need next, when that gate is known. */
fun gateNow(f: Flight, now: Instant): Endpoint? {
    val phase = FlightClock.phase(f, now)
    if (phase == FlightPhase.Cancelled || phase == FlightPhase.Diverted) return null
    return (if (phase.hasDeparted) f.arrival else f.departure).takeIf { !it.gate.isNullOrBlank() }
}

@Composable
private fun Heading(f: Flight, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AirlineTile(f.airlineIata, size = 36.dp)
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(f.number, style = Keepsky.type.small, color = c.ink, maxLines = 1)
                if (f.isSample) SampleBadge()
            }
            if (f.airlineName.isNotBlank()) Text(f.airlineName, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun End(end: Endpoint, offset: String?, modifier: Modifier, side: Alignment.Horizontal) {
    val c = Keepsky.colors
    Column(modifier, horizontalAlignment = side) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            RollingText(clock(end), Keepsky.type.small, if (end.delayMinutes >= LATE_MINUTES) c.warn else c.ink)
            if (offset != null) Text(offset, style = Keepsky.type.tiny, color = c.muted)
        }
        Text(end.airport.place, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Next(f: Flight, now: Instant) {
    val c = Keepsky.colors
    val next = FlightClock.nextMilestone(f, now)
    Column {
        Text(next?.label ?: tr("Arrived"), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        Box {
            if (next != null) Countdown(next.at, Keepsky.type.hero, c.ink)
            else Text(Fmt.ago(f.arrival.best, now), style = Keepsky.type.time, color = c.ink)
        }
    }
}
