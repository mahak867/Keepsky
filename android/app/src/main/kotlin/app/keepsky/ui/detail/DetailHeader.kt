package app.keepsky.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.ui.flights.gateNow
import app.keepsky.ui.kit.Beside
import app.keepsky.ui.kit.SideOrUnder
import app.keepsky.ui.kit.AirlineTile
import app.keepsky.ui.kit.Countdown
import app.keepsky.ui.kit.FlightPill
import app.keepsky.ui.kit.GateTile
import app.keepsky.ui.kit.LATE_MINUTES
import app.keepsky.ui.kit.RollingText
import app.keepsky.ui.kit.RouteArc
import app.keepsky.ui.kit.SampleBadge
import app.keepsky.ui.kit.arrivalOffset
import app.keepsky.ui.kit.clock
import app.keepsky.ui.kit.routeName
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Space
import java.time.Duration
import java.time.Instant

/** Which flight this is. Stays put while the rest scrolls. */
@Composable
fun FlightName(f: Flight, now: Instant, modifier: Modifier = Modifier) {
    val big = LocalDensity.current.fontScale >= 1.4f
    Column(modifier.fillMaxWidth().padding(start = Space.edge, end = Space.edge, bottom = Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
            AirlineTile(f.airlineIata)
            val name = @Composable {
                Column {
                    Row(Modifier.width(IntrinsicSize.Max), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        Text(f.number, Modifier.semantics { heading() }, style = Keepsky.type.small, color = Keepsky.colors.ink, maxLines = 1)
                        if (f.isSample) SampleBadge()
                    }
                    if (f.airlineName.isNotBlank()) Text(f.airlineName, style = MaterialTheme.typography.bodySmall, color = Keepsky.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (big) Box(Modifier.weight(1f)) { name() } else Beside({ FlightPill(f, now) }, Modifier.weight(1f), main = name)
        }
        if (big) FlightPill(f, now)
    }
}

/** Where, when, and how long until the next thing. */
@Composable
fun FlightLead(f: Flight, now: Instant, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    val big = LocalDensity.current.fontScale >= 1.4f
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Column {
            Text(routeName(f), style = MaterialTheme.typography.titleLarge, color = c.ink)
            Text(Fmt.day(f.departure.best, f.departure.airport.zone), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        }
        val off = f.phase == FlightPhase.Cancelled
        // The time it would have landed says nothing once it lands somewhere else.
        val lost = off || f.phase == FlightPhase.Diverted
        if (big) {
            End(f.departure, null, true, Alignment.Start, off)
            End(f.arrival, arrivalOffset(f), false, Alignment.Start, lost)
        } else Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            End(f.departure, null, true, Alignment.Start, off)
            RouteArc(
                FlightClock.gateProgress(f, now).toFloat(), if (off) c.muted else c.route, c.ink.takeIf { !off }, Modifier.weight(1f),
                hollow = FlightClock.phase(f, now) == FlightPhase.EnRoute && !FlightClock.position(f, now).isLive,
            )
            End(f.arrival, arrivalOffset(f), false, Alignment.End, lost)
        }
        if (lost) return@Column
        val gate = gateNow(f, now)
        SideOrUnder(gate?.let { { GateTile(it.gate.orEmpty(), it.terminal) } }) { Next(f, now) }
    }
}

@Composable
private fun End(end: Endpoint, offset: String?, leaves: Boolean, side: Alignment.Horizontal, off: Boolean) {
    val c = Keepsky.colors
    val late = end.delayMinutes >= LATE_MINUTES
    val moved = late || end.delayMinutes <= -LATE_MINUTES
    val was = clock(end, end.scheduled)
    val where = listOfNotNull(end.terminal?.let { tr("Terminal %@", it) }, end.gate?.let { tr("Gate %@", it) }).joinToString(" · ")
    val spoken = listOfNotNull(
        if (off) tr("Not going") else tr(if (leaves) "Departs %@" else "Arrives %@", clock(end)), if (offset != null) Fmt.day(end.best, end.airport.zone) else null,
        if (moved) tr("was %@", was) else null, end.airport.name, where.ifEmpty { null },
    ).joinToString(", ")
    Column(Modifier.clearAndSetSemantics { contentDescription = spoken }, horizontalAlignment = side) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            RollingText(clock(end), Keepsky.type.time.copy(textDecoration = if (off) TextDecoration.LineThrough else null), if (off) c.muted else if (late) c.warn else c.ink)
            if (offset != null) Text(offset, style = Keepsky.type.small, color = c.muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(end.airport.code, style = Keepsky.type.small, color = c.ink, maxLines = 1)
            if (moved && !off) Text(was, style = Keepsky.type.small.copy(textDecoration = TextDecoration.LineThrough), color = c.muted, maxLines = 1)
        }
        if (where.isNotEmpty() && !off) Text(
            where, Modifier.widthIn(max = 220.dp), style = MaterialTheme.typography.bodySmall, color = c.muted, textAlign = if (side == Alignment.End) TextAlign.End else TextAlign.Start,
        )
    }
}

@Composable
private fun Next(f: Flight, now: Instant) {
    val c = Keepsky.colors
    val next = FlightClock.nextMilestone(f, now)
    Column {
        Text(next?.label ?: tr("Arrived"), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        if (next != null) Countdown(next.at, Keepsky.type.hero, c.ink) else Text(Fmt.ago(f.arrival.best, now), style = Keepsky.type.time, color = c.ink)
    }
}

/** Whether the plane on the map is where it was reported or where we think it is, and how old the report is. */
@Composable
fun PositionBadge(f: Flight, now: Instant, modifier: Modifier = Modifier) {
    val phase = FlightClock.phase(f, now)
    if (phase != FlightPhase.EnRoute && phase != FlightPhase.TaxiOut) return
    val spot = FlightClock.position(f, now)
    val age = spot.age
    fun ago(d: Duration) = if (d.seconds < 60) tr("just now") else tr("%@ ago", Fmt.duration(d))
    val text = when {
        spot.isLive && age != null -> tr("Live · %@", ago(age))
        spot.isDeadReckoned && age != null -> tr("Estimated · last signal %@", ago(age))
        else -> tr("Estimated · no live signal")
    }
    Row(
        modifier.clip(Corner.pill).background(Color(0xD9141417)).border(1.dp, Color(0x33FFFFFF), Corner.pill).padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (spot.isLive) Icons.Rounded.Sensors else Icons.Rounded.CloudOff, null, Modifier.size(15.dp), tint = if (spot.isLive) Color(0xFF8BB7F0) else Color(0xFFA9AEB8))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1)
    }
}
