package app.keepsky.ui.flights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Fmt
import app.keepsky.core.flight.Trip
import app.keepsky.core.flight.TripEdits
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.ui.detail.Facts
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.Field
import app.keepsky.ui.kit.IconTap
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.JustRemoved
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.share.shareMessage
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

/** "Thu, Mar 14 – Sun, Mar 21", each day on the clock of its airport. */
private fun days(t: Trip): String {
    val from = Fmt.day(t.start, t.legs.first().departure.airport.zone)
    val to = Fmt.day(t.end, t.legs.last().arrival.airport.zone)
    return if (from == to) from else "$from – $to"
}

/** Trips of more than one flight, each a door to its page. */
@Composable
fun TripRows(trips: List<Trip>, modifier: Modifier = Modifier, onOpen: (Trip) -> Unit) = RowGroup(modifier) {
    for (t in trips) LinkRow(t.name, { onOpen(t) }, icon = Icons.Rounded.Luggage, detail = "${t.route}\n${days(t)}")
}

/** One trip: its flights with the stops between them, and what to call it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripScreen(flightId: String, flights: FlightsModel, nav: Navigator) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val state by flights.state.collectAsState()
    val now by rememberNow(30_000)
    val trips = Trip.all(state.flights, state.settings.trips)
    val at = trips.indexOfFirst { t -> t.legs.any { it.id == flightId } }
    val trip = trips.getOrNull(at)
    LaunchedEffect(trip == null, state.loaded) { if (state.loaded && trip == null) nav.back() }
    fun edit(how: (TripEdits) -> TripEdits) { flights.updateSettings { it.copy(trips = how(it.trips)) }; device.tap() }
    val actions = FlightActions(
        open = { nav.open(Screen.FlightDetail(it.id)) }, share = { device.shareText(shareMessage(it, now, null, state.settings.displayName)) }, post = null,
        setAlerts = { f, level -> flights.setAlerts(f.id, level) }, delete = { f -> flights.remove(f.id); JustRemoved.flight = f; device.tap(Device.Tap.Warning) },
    )
    Column(Modifier.fillMaxSize().background(c.sheet).statusBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(tr("Trip"), { nav.back() }, Modifier.widthIn(max = Space.reading)) {
            if (trip != null) IconTap(Icons.Rounded.Share, tr("Share trip"), { device.shareText(words(trip)) })
        }
        if (trip == null) return@Column
        var typed by rememberSaveable(trip.id) { mutableStateOf(trip.givenName.orEmpty()) }
        val edits = state.settings.trips
        LazyColumn(Modifier.widthIn(max = Space.reading).fillMaxSize(), contentPadding = PaddingValues(horizontal = Space.edge, vertical = Space.s), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            item(key = "lead") {
                Column(Modifier.padding(horizontal = Space.xs).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.xs)) {
                    Text(trip.name, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = c.ink)
                    Text(days(trip), style = MaterialTheme.typography.bodyLarge, color = c.muted)
                }
            }
            item(key = "facts") {
                KeepskyCard {
                    Facts(listOf(tr("Flights") to "${trip.legs.size}", tr("Door to door") to Fmt.long(trip.doorToDoor), tr("Distance") to Fmt.distance(trip.distanceKm, state.settings.useMiles)))
                }
            }
            trip.legs.forEachIndexed { i, leg ->
                item(key = leg.id) { RowGroup { FlightRow(leg, now, actions) } }
                trip.stops.getOrNull(i)?.let { stop ->
                    item(key = "stop/${leg.id}") {
                        val moves = stop.at.code != stop.next.code
                        // Under each other in large letters.
                        FlowRow(Modifier.fillMaxWidth().padding(horizontal = Space.m), Arrangement.SpaceBetween, Arrangement.Center) {
                            Row(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
                            Icon(if (moves) Icons.Rounded.Train else Icons.Rounded.Schedule, null, Modifier.size(20.dp), tint = if (moves) c.warn else c.muted)
                            Text(
                                if (moves) tr("%@ to get from %@ to %@", Fmt.duration(stop.time), stop.at.code, stop.next.code) else tr("%@ in %@", Fmt.duration(stop.time), stop.at.place),
                                Modifier.widthIn(max = 200.dp), style = MaterialTheme.typography.bodyMedium, color = if (moves) c.warn else c.muted,
                            )
                            }
                            if (!trip.legs[i].isSample) PillButton(tr("Split here"), { edit { it.split(trip.legs[i + 1]) } }, icon = Icons.Rounded.ContentCut, quiet = true)
                        }
                    }
                }
            }
            if (trip.legs.none { it.isSample }) {
                item(key = "name") {
                    KeepskyCard {
                        SectionTitle(tr("Name"))
                        Field(tr("What you call this trip"), typed, { typed = it.take(TripEdits.MOST_LETTERS); flights.updateSettings { s -> s.copy(trips = s.trips.rename(trip, typed)) } }, hint = tr("Trip to %@", trip.destination.place))
                    }
                }
                val next = trips.getOrNull(at + 1)?.takeIf { it.legs.none { f -> f.isSample } }
                val changed = trip.legs.any { it.id in edits.splits || it.id in edits.joins }
                if (next != null || changed) item(key = "change") {
                    RowGroup {
                        if (next != null) LinkRow(tr("Add the next trip to this one"), { edit { it.join(next, trip) } }, icon = Icons.Rounded.Link, detail = "${next.route}\n${days(next)}", arrow = false)
                        if (changed) LinkRow(tr("Put it back as it was"), { edit { it.reset(trip) } }, icon = Icons.Rounded.Restore, detail = tr("Flights less than two days apart go together"), arrow = false)
                    }
                }
            }
            item(key = "end") { Column(Modifier.navigationBarsPadding()) {} }
        }
    }
}

/** What a message says about the trip. Never a seat, a booking code or a note. */
private fun words(t: Trip): String = buildList {
    add("${t.name}, ${days(t)}")
    for (l in t.legs) {
        val (from, to) = l.departure.airport to l.arrival.airport
        add("${l.number} ${from.code} → ${to.code}, ${Fmt.day(l.departure.best, from.zone)} ${Fmt.time(l.departure.best, from.zone)} – ${Fmt.time(l.arrival.best, to.zone)}")
    }
}.joinToString("\n")
