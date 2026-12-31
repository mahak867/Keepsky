package app.keepsky.core.flight

import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.travel.ConnectionPlan.Rating
import app.keepsky.core.travel.Connections
import java.time.Duration
import java.time.Instant

/** The time between two flights at the airport where one ends and the other starts. */
data class Connection(val place: String, val minutes: Long, val tight: Boolean) {
    val text: String
        get() = when {
            minutes < 0 -> tr("This now lands after your next flight leaves %@", place)
            tight -> tr("Tight: %@ to change planes in %@", Fmt.duration(Duration.ofMinutes(minutes)), place)
            else -> tr("%@ to change planes in %@", Fmt.duration(Duration.ofMinutes(minutes)), place)
        }

    companion object {
        /** Null when these two aren't a change of planes. Rated as the app rates it, so a widget and the flight's page agree. */
        fun between(a: Flight, b: Flight, citizenship: String = ""): Connection? {
            val planned = Duration.between(a.arrival.scheduled, b.departure.scheduled)
            if (a.arrival.airport.code != b.departure.airport.code || planned.isNegative || planned > Duration.ofHours(12)) return null
            val plan = Connections.plan(a, b, citizenship)
            return Connection(a.arrival.airport.place, plan.layoverMinutes.toLong(), plan.rating == Rating.Tight || plan.rating == Rating.Risky)
        }
    }
}

/** Which flight matters now, the same everywhere: the home screen, the widgets. */
object FlightPick {
    val JUST_LANDED: Duration = Duration.ofHours(6)

    /** In the air first, then the next to leave, then one that landed in the last six hours. */
    fun featured(flights: List<Flight>, now: Instant): Flight? {
        flights.firstOrNull { val p = FlightClock.phase(it, now); p.hasDeparted && !p.isFinished || isDivertedNow(it, now) }?.let { return it }
        flights.filter { it.arrival.best > now && it.phase != FlightPhase.Cancelled && it.phase != FlightPhase.Diverted }
            .minByOrNull { it.departure.best }?.let { return it }
        return flights.filter { it.phase != FlightPhase.Cancelled && it.arrival.best <= now && Duration.between(it.arrival.best, now) < JUST_LANDED }
            .maxByOrNull { it.arrival.best }
    }

    /** On the way to another airport, or just there. That is when you look at it most. */
    private fun isDivertedNow(f: Flight, now: Instant): Boolean =
        f.phase == FlightPhase.Diverted && f.departure.best <= now && now < FlightClock.landing(f) + Duration.ofHours(1)

    /** Flights a widget can be told to follow: in the air, then the ones to come, then what landed in the last two days, newest first. */
    fun pickable(flights: List<Flight>, now: Instant): List<Flight> {
        fun rank(f: Flight): Int? {
            val phase = FlightClock.phase(f, now)
            return when {
                phase.hasDeparted && !phase.isFinished -> 0
                !phase.hasDeparted && phase != FlightPhase.Cancelled && f.arrival.best > now -> 1
                f.arrival.best <= now && Duration.between(f.arrival.best, now) < Duration.ofHours(48) -> 2
                else -> null
            }
        }
        val ranked = flights.mapNotNull { f -> rank(f)?.let { it to f } }
        fun of(rank: Int) = ranked.filter { it.first == rank }.map { it.second }
        return of(0).sortedBy { it.departure.best } + of(1).sortedBy { it.departure.best } + of(2).sortedByDescending { it.arrival.best }
    }

    /** "LHR → JFK · Mon 1 Jun". */
    fun subtitle(f: Flight): String =
        "${f.departure.airport.code} → ${f.arrival.airport.code} · ${Fmt.day(f.departure.best, f.departure.airport.zone)}"
}

/** Your flights around the one that matters now, joined by stops of up to a day: a connection, not a stay. Never empty. */
data class TripChain(val legs: List<Flight>, val current: Int) {
    val now: Flight get() = legs[current]

    /** "LHR → DXB → BLR". A leg that starts somewhere else adds both its ends; a long trip keeps its first two stops and the last. */
    val route: String
        get() {
            val parts = mutableListOf(mutableListOf(legs[0].departure.airport.code, legs[0].arrival.airport.code))
            for (leg in legs.drop(1)) {
                if (leg.departure.airport.code == parts.last().last()) parts.last() += leg.arrival.airport.code
                else parts += mutableListOf(leg.departure.airport.code, leg.arrival.airport.code)
            }
            val stops = parts.flatten()
            return if (stops.size > MOST_STOPS) "${stops[0]} → ${stops[1]} → … → ${stops.last()}" else parts.joinToString(" · ") { it.joinToString(" → ") }
        }

    /** The rows that fit in [limit]: always the current leg, and rather the ones to come than the ones behind you. */
    fun shown(limit: Int): IntRange {
        if (legs.size <= limit) return legs.indices
        val start = (current - 1).coerceIn(0, legs.size - limit).let { if (limit == 1) current else it }
        return start until start + limit
    }

    companion object {
        private const val MOST_STOPS = 5
        private val LONGEST_STOP: Duration = Duration.ofHours(24)

        fun of(flights: List<Flight>, now: Instant): TripChain? {
            val featured = FlightPick.featured(flights, now) ?: return null
            // A made-up trip never joins one of yours.
            val mine = flights.filter { it.isSample == featured.isSample }.sortedBy { it.departure.best }
            val at = mine.indexOfFirst { it.id == featured.id }
            var first = at
            var last = at
            while (first > 0 && linked(mine[first - 1], mine[first])) first--
            while (last < mine.lastIndex && linked(mine[last], mine[last + 1])) last++
            return TripChain(mine.subList(first, last + 1).toList(), at - first)
        }

        /** Two flights at the same time aren't one journey, unless the first is late for the second at the same airport. */
        private fun linked(a: Flight, b: Flight): Boolean {
            val stop = Duration.between(a.arrival.best, b.departure.best)
            return stop <= LONGEST_STOP && (!stop.isNegative || a.arrival.airport.code == b.departure.airport.code)
        }
    }
}
