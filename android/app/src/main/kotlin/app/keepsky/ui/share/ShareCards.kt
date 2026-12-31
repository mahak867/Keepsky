package app.keepsky.ui.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.AlternateFlights
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.FlightProblem
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.ui.feed.Avatar
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

// Cards on a flight's own page.

/** The way to its live page. Not there without a server, unless one is still on from before. */
@Composable
fun LivePageRow(f: Flight, now: Instant, nav: Navigator) {
    val state by LocalSharing.current.pages.state.collectAsState()
    val on = state.page(f.id, now) != null
    if (!hasLivePage(f, now)) return
    RowGroup {
        LinkRow(
            if (on) tr("Live page on") else tr("Share live page"), { nav.open(Screen.Live(f.id)) }, icon = Icons.Rounded.Podcasts,
            detail = if (on) tr("Send the link again, or stop it") else tr("A link to follow this flight in a browser, without the app"), value = if (on) tr("On") else null,
        )
    }
}

@Composable
fun hasLivePage(f: Flight, now: Instant): Boolean {
    val state by LocalSharing.current.pages.state.collectAsState()
    return state.page(f.id, now) != null || state.available && !f.isSample && FlightClock.phase(f, now) != FlightPhase.Arrived
}

/** Whose flight this is, on top of a friend's. */
@Composable
fun SharedBy(name: String, nav: Navigator) = RowGroup {
    LinkRow(tr("Shared by %@", name), { nav.open(Screen.Person(name)) }, detail = tr("It never counts as one of yours. Alerts and more about their flights"))
}

/** A friend's name beside a small mark in their colour. */
@Composable
fun FriendName(name: String, modifier: Modifier = Modifier) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Avatar(name, name, null, 20.dp)
    Text(name, style = MaterialTheme.typography.labelLarge, color = Keepsky.colors.ink, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

/** When to be at the airport for someone who lands: 25 minutes after the gate, or 45 when a border is crossed. */
@Composable
fun PickupCard(f: Flight, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    val abroad = f.departure.airport.country != f.arrival.airport.country
    val zone = f.arrival.airport.zone
    val time = Fmt.timeNamingZone(f.arrival.best + Duration.ofMinutes(if (abroad) 45 else 25), zone, f.arrival.airport.place)
    val place = f.arrival.terminal?.let { tr("Terminal %@", it) } ?: f.arrival.airport.code
    val belt = f.arrival.baggageBelt
    KeepskyCard(modifier) {
        SectionTitle(tr("Picking them up"))
        Text(tr("Meet around %@ at %@", time, place), style = Keepsky.type.figure, color = c.ink)
        Text(
            when {
                belt != null && abroad -> tr("That allows time to reach the gate, clear passport control and collect bags from belt %@.", belt)
                belt != null -> tr("That allows time to reach the gate and collect bags from belt %@.", belt)
                abroad -> tr("That allows time to reach the gate, clear passport control and collect bags.")
                else -> tr("That allows time to reach the gate and collect bags.")
            },
            style = MaterialTheme.typography.bodyMedium, color = c.muted,
        )
    }
}

/** Other nonstop flights to the same airport. Asked for only on a tap, because it costs one lookup on the reader's own key. */
@Composable
fun AlternatesCard(f: Flight, now: Instant, flights: FlightsModel, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    val scope = rememberCoroutineScope()
    val state by flights.state.collectAsState()
    val cancelled = f.phase == FlightPhase.Cancelled
    var answer by remember(f.id) { mutableStateOf<AlternateFlights.Answer?>(null) }
    var busy by remember(f.id) { mutableStateOf(false) }
    val from = f.departure.airport.code
    val to = f.arrival.airport.code
    KeepskyCard(modifier) {
        SectionTitle(tr("Other nonstop flights"))
        when (val a = answer) {
            is AlternateFlights.Answer.Found -> if (a.options.isEmpty()) Text(
                if (cancelled) tr("No other nonstop flights from %@ to %@ in the next %@ hours.", from, to, AlternateFlights.SEARCH_HOURS) else tr("No nonstop flight from %@ to %@ leaves before yours now does.", from, to),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = c.muted,
            ) else {
                for (o in a.options) Option(o, f)
                Text(tr("Show one of these to the airline when you ask to be moved. Seats aren't shown, so check with them."), style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            else -> {
                Text(
                    if (state.source.canLookUp) tr("Check %@'s departures for the next %@ hours. Uses 1 of your monthly flight lookups.", from, AlternateFlights.SEARCH_HOURS)
                    else tr("With a flight-data key in Settings, Keepsky can look through %@'s departures for you.", from),
                    style = MaterialTheme.typography.bodyMedium, color = c.muted,
                )
                if (a is AlternateFlights.Answer.Failed) Notice(
                    if (a.problem.kind == FlightProblem.Kind.Server) tr("Couldn't load the departures board. Try again in a minute.") else a.problem.message,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, offline = a.problem.kind == FlightProblem.Kind.Offline,
                )
                if (state.source.canLookUp) SoftButton(tr("Find other flights"), {
                    busy = true
                    scope.launch { try { answer = flights.alternates(f.id) } finally { busy = false } }
                }, Modifier.fillMaxWidth(), Icons.Rounded.Search, busy = busy)
            }
        }
    }
}

@Composable
private fun Option(o: AlternateFlights.Option, f: Flight) {
    val c = Keepsky.colors
    val time = Fmt.time(o.row.best, f.departure.airport.zone)
    val detail = listOfNotNull(
        o.row.airline.ifEmpty { null }, o.row.gate?.let { tr("Gate %@", it) }, o.row.statusLabel.takeIf { o.row.revised != null && o.row.revised != o.row.scheduled },
        o.minutesEarlier?.takeIf { it > 0 }?.let { tr("%@ before yours", Fmt.duration(Duration.ofMinutes(it.toLong()))) },
    ).joinToString(" · ")
    val spoken = listOfNotNull(time, o.row.number, if (o.sameAirline) tr("Same airline") else null, detail.ifEmpty { null }).joinToString(", ")
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clearAndSetSemantics { contentDescription = spoken }, horizontalArrangement = Arrangement.spacedBy(Space.l), verticalAlignment = Alignment.CenterVertically) {
        Text(time, style = Keepsky.type.figure, color = c.ink, maxLines = 1)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                Text(o.row.number, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = c.ink, maxLines = 1)
                if (o.sameAirline) Text(tr("Same airline"), Modifier.clip(Corner.pill).background(c.route.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = c.route)
            }
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}
