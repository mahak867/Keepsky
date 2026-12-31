package app.keepsky.ui.flights

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.travel.ConnectionPlan
import app.keepsky.core.travel.Connections
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Your flights in the order you need them: the one that matters now, then by day, then what is over. */
data class HomeList(
    val featured: Flight?,
    val days: List<Day>,
    /** Newest first. */
    val past: List<Flight>,
    /** By the id of the flight that lands first. */
    val connections: Map<String, ConnectionPlan>,
) {
    data class Day(val key: String, val title: String, val flights: List<Flight>)

    val upcoming: List<Flight> get() = (listOfNotNull(featured) + days.flatMap { it.flights }).sortedBy { it.departure.best }

    companion object {
        fun of(flights: List<Flight>, now: Instant, citizenship: String = "", phone: ZoneId = ZoneId.systemDefault()): HomeList {
            val (past, ahead) = flights.partition { isOver(it, now) }
            val featured = featured(flights, now)
            val today = now.atZone(phone).toLocalDate()
            fun title(day: LocalDate, f: Flight) = when (day) {
                today -> tr("Today")
                today.plusDays(1) -> tr("Tomorrow")
                else -> Fmt.day(f.departure.best, f.departure.airport.zone)
            }
            val days = ahead.filter { it.id != featured?.id }
                .groupBy { maxOf(it.departure.best.atZone(it.departure.airport.zone).toLocalDate(), today) }
                .toSortedMap().map { (day, on) -> Day(day.toString(), title(day, on.first()), on.sortedBy { it.departure.best }) }
            return HomeList(featured, days, past.filter { it.id != featured?.id }.sortedByDescending { it.departure.best }, Connections.plans(Connections.active(flights, now), citizenship).associateBy { it.first.id })
        }

        private fun isOver(f: Flight, now: Instant): Boolean =
            f.arrival.best <= now || f.phase == FlightPhase.Diverted || f.phase == FlightPhase.Cancelled && f.departure.scheduled <= now

        /** In the air first, then the next to leave, then one that landed in the last six hours. */
        fun featured(flights: List<Flight>, now: Instant): Flight? {
            flights.firstOrNull { val p = FlightClock.phase(it, now); p.hasDeparted && !p.isFinished }?.let { return it }
            flights.filter { it.arrival.best > now && it.phase != FlightPhase.Cancelled && it.phase != FlightPhase.Diverted }
                .minByOrNull { it.departure.best }?.let { return it }
            return flights.filter { it.phase != FlightPhase.Cancelled && it.arrival.best <= now && Duration.between(it.arrival.best, now) < Duration.ofHours(6) }
                .maxByOrNull { it.arrival.best }
        }
    }
}
