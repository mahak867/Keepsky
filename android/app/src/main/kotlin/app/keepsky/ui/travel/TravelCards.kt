package app.keepsky.ui.travel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.flight.Trip
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.travel.AirportStop
import app.keepsky.core.travel.Connections
import app.keepsky.core.travel.PassengerRights
import app.keepsky.core.travel.Phrasebook
import app.keepsky.core.travel.ScheduleChange
import app.keepsky.ui.flights.TripRows
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Keepsky
import app.keepsky.core.flight.AlternateFlights
import app.keepsky.ui.share.AlternatesCard
import app.keepsky.ui.share.PickupCard
import java.time.Duration
import java.time.Instant

// What helps you make this flight and the next one. The flight's page shows [travelFirst] before its own cards and
// [travelLater] after them.

/** What can't wait. */
fun LazyListScope.travelFirst(f: Flight, now: Instant, state: FlightsState, flights: FlightsModel, nav: Navigator) {
    if (f.isFriend) {
        if (!f.isTrouble && FlightClock.phase(f, now) != FlightPhase.Arrived) item(key = "pickup") { PickupCard(f) }
        return
    }
    val plans = Connections.plans(Connections.active(state.flights, now), state.settings.citizenship, state.settings.useMiles)
    val phase = FlightClock.phase(f, now)
    if (!phase.hasDeparted) ScheduleChange.of(f)?.let { item(key = "changed") { ScheduleChangeCard(f, it) } }
    // A cancelled or diverted flight says so first, and what you're owed right after.
    if (!f.isTrouble && PassengerRights.assess(f).isNotEmpty()) item(key = "rights") { RightsCard(f) }
    if (!f.isTrouble && AlternateFlights.applies(f, phase)) item(key = "others") { AlternatesCard(f, now, flights) }
    // From the day before, setting off in time comes first.
    if (phase == FlightPhase.CheckIn) {
        item(key = "leave") { LeaveCard(f, now, state, flights, nav) }
        if (wakes(f, now, state)) item(key = "wake") { WakeCard(f, now, state, flights) }
    }
    plans.firstOrNull { it.next.id == f.id }?.let { item(key = "arriving") { ConnectionCard(it, now, incoming = true) } }
    plans.firstOrNull { it.first.id == f.id }?.let { item(key = "connection") { ConnectionCard(it, now, incoming = false) } }
}

/** What is there when you plan. */
fun LazyListScope.travelLater(f: Flight, now: Instant, state: FlightsState, flights: FlightsModel, nav: Navigator) {
    if (f.isFriend) return
    val phase = FlightClock.phase(f, now)
    Trip.all(state.flights, state.settings.trips).firstOrNull { t -> t.legs.size > 1 && t.legs.any { it.id == f.id } }?.let { trip -> item(key = "trip") { TripRows(listOf(trip)) { nav.open(Screen.Trip(f.id)) } } }
    if (phase < FlightPhase.TaxiOut && phase != FlightPhase.CheckIn) {
        item(key = "leave") { LeaveCard(f, now, state, flights, nav) }
        if (wakes(f, now, state)) item(key = "wake") { WakeCard(f, now, state, flights) }
    }
    if (f.isTrouble) return
    if (phase < FlightPhase.Landed) {
        // Nobody reports on a made-up flight's day.
        if (!f.isSample && Duration.between(now, f.departure.best) < WEATHER_AHEAD) {
            item(key = "conditions") { ConditionsCard(f, now) }
            item(key = "outlook") { OutlookCard(f, now) }
            item(key = "hazards") { HazardsCard(f, now) }
        }
        if (!f.isSample && AirportStop.isNear(f, now)) item(key = "guide") {
            val stops = stopsOf(f, Connections.plans(Connections.active(state.flights, now), state.settings.citizenship, state.settings.useMiles))
            GuideCard(f, if (phase.hasDeparted) stops.drop(1) else stops, nav)
        }
        item(key = "arrival forecast") { ArrivalForecastCard(f, now) }
        item(key = "window side") { WindowSideCard(f) }
        item(key = "on arrival") { ArrivalCard(f) }
    }
    Phrasebook.language(f, now)?.let { language ->
        item(key = "phrases") { PhrasebookCard(language, state.settings.addresses[f.id].orEmpty(), { typed -> flights.updateSettings { s -> s.copy(addresses = (s.addresses - f.id).let { if (typed.isBlank()) it else it + (f.id to typed) }) } }) }
    }
    // Nobody rides to a made-up flight, or from one that landed hours ago.
    if (!f.isSample && now < f.arrival.best + Duration.ofHours(3)) item(key = "helpers") { TripHelpersCard(f, now, state.settings.displayName) }
    if (phase < FlightPhase.TaxiOut) item(key = "calendar") { CalendarButton(f, now) }
    item(key = "footprint") { FootprintCard(f, state.settings.useMiles) }
}

/** Further ahead, today's weather says nothing about your day. */
private val WEATHER_AHEAD: Duration = Duration.ofHours(48)

private val Flight.isTrouble get() = phase == FlightPhase.Cancelled || phase == FlightPhase.Diverted

@Composable
internal fun Hairline() = Box(Modifier.fillMaxWidth().height(1.dp).background(Keepsky.colors.line.copy(alpha = 0.7f)))
