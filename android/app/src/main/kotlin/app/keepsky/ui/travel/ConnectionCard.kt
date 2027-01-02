package app.keepsky.ui.travel

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.TransferWithinAStation
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.travel.AirportStop
import app.keepsky.core.travel.ConnectionPlan
import app.keepsky.core.travel.Connections
import app.keepsky.core.travel.Places
import app.keepsky.core.travel.walking
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.KeepskyColors
import app.keepsky.ui.theme.Space
import java.time.Duration
import java.time.Instant

internal fun KeepskyColors.rating(r: ConnectionPlan.Rating): Color = when (r) {
    ConnectionPlan.Rating.Relaxed -> ok
    ConnectionPlan.Rating.Normal -> sky
    ConnectionPlan.Rating.Tight -> warn
    ConnectionPlan.Rating.Risky -> bad
}

private val ConnectionPlan.Rating.icon: ImageVector
    get() = when (this) {
        ConnectionPlan.Rating.Risky -> Icons.Rounded.Warning
        ConnectionPlan.Rating.Tight -> Icons.Rounded.ErrorOutline
        else -> Icons.Rounded.CheckCircle
    }

@Suppress("DEPRECATION")
private val ConnectionPlan.Kind.icon: ImageVector
    get() = when (this) {
        ConnectionPlan.Kind.Aircraft -> Icons.Rounded.AirplanemodeActive
        ConnectionPlan.Kind.Passport -> Icons.Rounded.Badge
        ConnectionPlan.Kind.Bags -> Icons.Rounded.Luggage
        ConnectionPlan.Kind.Customs -> Icons.Rounded.VerifiedUser
        ConnectionPlan.Kind.Security -> Icons.Rounded.Security
        ConnectionPlan.Kind.Road -> Icons.Rounded.LocalTaxi
        ConnectionPlan.Kind.Terminal -> Icons.Rounded.DirectionsBus
        ConnectionPlan.Kind.Walk -> Icons.Rounded.DirectionsWalk
        ConnectionPlan.Kind.Doors -> Icons.Rounded.MeetingRoom
    }

private fun span(minutes: Int) = Fmt.duration(Duration.ofMinutes(minutes.toLong()))

private val missed: (ConnectionPlan) -> String = { tr("This now lands after your next flight leaves %@", it.next.departure.airport.place) }

/** Between two flights of a list: how long you have, and how that looks. Opens the next flight. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionRow(plan: ConnectionPlan, modifier: Modifier = Modifier, onOpen: (() -> Unit)? = null) {
    val c = Keepsky.colors
    val tint = c.rating(plan.rating)
    val airport = plan.first.arrival.airport.code
    val time = span(plan.layoverMinutes)
    val spoken = if (plan.layoverMinutes < 0) missed(plan) else tr("%@ at %@. Connection check: %@", time, airport, plan.rating.connectionLabel)
    Row(
        (if (onOpen != null) Modifier.clickable(role = Role.Button, onClickLabel = tr("Opens the next flight"), onClick = onOpen) else Modifier)
            .then(modifier).fillMaxWidth().heightIn(min = if (onOpen != null) Space.touch else 0.dp).clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (plan.rating == ConnectionPlan.Rating.Risky) Icons.Rounded.Warning else Icons.Rounded.TransferWithinAStation, null, Modifier.size(18.dp), tint = tint)
        if (plan.layoverMinutes < 0) Text(spoken, style = MaterialTheme.typography.bodySmall, color = tint)
        else FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Text(tr("%@ at %@", time, airport), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
            Text(plan.rating.connectionLabel, style = MaterialTheme.typography.bodyMedium, color = tint)
        }
    }
}

/** The change of planes before or after a flight, step by step. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionCard(counted: ConnectionPlan, now: Instant, incoming: Boolean, modifier: Modifier = Modifier) {
    // Timed from where the two gates really lie, once the map has both.
    val known = !counted.differentAirport && counted.first.arrival.gate != null && counted.next.departure.gate != null && !counted.first.isSample && LocalAirportMap.current != null
    val walk = if (known && AirportStop.isNear(counted.first, now)) (rememberGuide(AirportStop.of(counted.first, null, counted).last()) as? Asked.Here)?.guide?.walk else null
    val plan = remember(counted, walk) { walk?.let(counted::walking) ?: counted }
    val c = Keepsky.colors
    val hub = plan.first.arrival.airport
    val device = LocalDevice.current
    val tint = c.rating(plan.rating)
    KeepskyCard(modifier) {
        SectionTitle(if (incoming) tr("Arriving from %@", plan.first.number) else tr("Connection at %@", hub.code))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
                Icon(plan.rating.icon, null, Modifier.size(22.dp), tint = tint)
                Text(plan.rating.label, style = Keepsky.type.figure, color = tint)
            }
            if (plan.layoverMinutes < 0) Text(missed(plan), style = MaterialTheme.typography.bodyMedium, color = c.ink)
            else FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                Text(tr("%@ layover", span(plan.layoverMinutes)), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                Text(tr("Minimum %@ min", plan.minimumConnection), Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
        Text(plan.gatesSentence, style = MaterialTheme.typography.bodyMedium, color = c.muted)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { for (s in plan.steps) StepRow(s.kind.icon, s.title, s.minutes) }
        Hairline()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.l), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            val margin = plan.marginMinutes
            Text(
                if (margin >= 60) tr("%@ spare", span(margin)) else if (margin >= 0) tr("%@ min to spare", margin) else tr("%@ min short", -margin),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = if (margin < 0) c.bad else if (margin < 15 || plan.rating == ConnectionPlan.Rating.Risky) c.warn else c.ok,
            )
            Connections.doorsClose(plan, now)?.let { Text(tr("Doors close %@", Fmt.relative(it, now)), Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodyMedium, color = c.ink) }
        }
        if (plan.rating == ConnectionPlan.Rating.Risky) Text(
            tr("This connection is at risk. Ask the crew before landing about seating near the front, and check the airline app for later options."),
            style = MaterialTheme.typography.bodyMedium, color = c.bad,
        )
        Text(tr("Keepsky's own estimate, not the airline's."), style = MaterialTheme.typography.bodySmall, color = c.muted)
        PillButton(tr("Open terminal map"), { device.openMap(hub.coord, Places.destinationName(hub, plan.next.departure.terminal)) }, icon = Icons.Rounded.Map)
    }
}

/** One step and its minutes. */
@Composable
internal fun StepRow(icon: ImageVector, title: String, minutes: Int) {
    val c = Keepsky.colors
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.m), if (LocalDensity.current.fontScale >= 1.4f) Alignment.Top else Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = c.sky)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.ink)
        Text(tr("%@ min", minutes), style = MaterialTheme.typography.bodyMedium, color = c.muted)
    }
}
