package app.keepsky.ui.flights

import app.keepsky.core.flight.FlightPick
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

typealias Connection = app.keepsky.core.flight.Connection

/** Your flights in the order you need them: the one that matters now, then by day, then what is over. */
data class HomeList(
    val featured: Flight?,
    val days: List<Day>,
    /** Newest first. */
    val past: List<Flight>,
    /** By the id of the flight that lands first. */
    val connections: Map<String, Connection>,
) {
    data class Day(val key: String, val title: String, val flights: List<Flight>)

    val upcoming: List<Flight> get() = (listOfNotNull(featured) + days.flatMap { it.flights }).sortedBy { it.departure.best }

    companion object {
        fun of(flights: List<Flight>, now: Instant, phone: ZoneId = ZoneId.systemDefault()): HomeList {
            val (past, ahead) = flights.partition { isOver(it, now) }
            val featured = FlightPick.featured(flights, now)
            val today = now.atZone(phone).toLocalDate()
            fun title(day: LocalDate, f: Flight) = when (day) {
                today -> tr("Today")
                today.plusDays(1) -> tr("Tomorrow")
                else -> Fmt.day(f.departure.best, f.departure.airport.zone)
            }
            val days = ahead.filter { it.id != featured?.id }
                .groupBy { maxOf(it.departure.best.atZone(it.departure.airport.zone).toLocalDate(), today) }
                .toSortedMap().map { (day, on) -> Day(day.toString(), title(day, on.first()), on.sortedBy { it.departure.best }) }
            return HomeList(featured, days, past.filter { it.id != featured?.id }.sortedByDescending { it.departure.best }, connections(ahead))
        }

        private fun isOver(f: Flight, now: Instant): Boolean =
            f.arrival.best <= now || f.phase == FlightPhase.Diverted || f.phase == FlightPhase.Cancelled && f.departure.scheduled <= now

        private fun connections(ahead: List<Flight>): Map<String, Connection> = ahead
            .filter { it.phase != FlightPhase.Cancelled && it.phase != FlightPhase.Diverted }
            .sortedBy { it.departure.scheduled }.zipWithNext()
            .mapNotNull { (a, b) -> Connection.between(a, b)?.let { a.id to it } }.toMap()
    }
}
