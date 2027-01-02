package app.keepsky.core.flight

import app.keepsky.core.geo.GeoMath
import app.keepsky.core.geo.distanceKm
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant

/** What you changed about your trips, by the flights' ids. The flights themselves stay as they are. */
@Serializable
data class TripEdits(
    /** A trip's own name, kept with its first flight. */
    val names: Map<String, String> = emptyMap(),
    /** Flights that always start a trip. */
    val splits: Set<String> = emptySet(),
    /** Flight by flight: the first always belongs to the trip of the second. */
    val joins: Map<String, String> = emptyMap(),
) {
    /** An empty [name] goes back to the one Keepsky gives it. */
    fun rename(trip: Trip, name: String): TripEdits {
        val clean = name.trim().take(MOST_LETTERS)
        return copy(names = names - trip.legs.map { it.id }.toSet() + if (clean.isEmpty()) emptyMap() else mapOf(trip.id to clean))
    }

    fun split(before: Flight) = copy(splits = splits + before.id, joins = joins - before.id)
    fun join(next: Trip, to: Trip) = copy(splits = splits - next.id, joins = joins + (next.id to (to.legs.lastOrNull { it.departure.best < next.start } ?: to.legs.first()).id))
    fun reset(trip: Trip) = trip.legs.map { it.id }.toSet().let { ids -> copy(names = names - ids, splits = splits - ids, joins = joins - ids) }

    /** For flights that go on under another id. */
    fun renamed(ids: Map<String, String>): TripEdits {
        fun now(id: String) = ids[id] ?: id
        return TripEdits(names.mapKeys { now(it.key) }, splits.map(::now).toSet(), joins.entries.associate { now(it.key) to now(it.value) })
    }

    companion object { const val MOST_LETTERS = 60 }
}

/** Your flights that belong together, the earliest first. Never empty. */
data class Trip(val legs: List<Flight>, val givenName: String? = null) {
    data class Stop(val at: Airport, val next: Airport, val time: Duration)

    /** The first flight's, so that a trip stays the same one while later flights come and go. */
    val id: String get() = legs.first().id
    val start: Instant get() = legs.first().departure.best
    val end: Instant get() = legs.last().arrival.best
    val distanceKm: Double get() = legs.sumOf { it.distanceKm }
    val doorToDoor: Duration get() = maxOf(Duration.ZERO, Duration.between(start, end))
    val stops: List<Stop> get() = legs.zipWithNext { a, b -> Stop(a.arrival.airport, b.departure.airport, maxOf(Duration.ZERO, Duration.between(a.arrival.best, b.departure.best))) }

    private val isRound: Boolean get() = legs.size > 1 && legs.first().departure.airport.let { a -> legs.last().arrival.airport.let { b -> a.code == b.code || a.city.isNotEmpty() && a.city == b.city } }

    /** The farthest place on a round trip, else where it ends. */
    val destination: Airport
        get() = if (isRound) legs.map { it.arrival.airport }.maxBy { GeoMath.distanceKm(legs.first().departure.airport.coord, it.coord) } else legs.last().arrival.airport
    val name: String get() = givenName ?: tr("Trip to %@", destination.place)

    /** "MAA → DXB → LHR · CDG → MAA": a dot where you get to the next airport by yourself. A long one keeps its first stops and the last. */
    val route: String
        get() {
            val parts = mutableListOf(mutableListOf(legs[0].departure.airport.code))
            for (l in legs) { if (parts.last().last() != l.departure.airport.code) parts += mutableListOf(l.departure.airport.code); parts.last() += l.arrival.airport.code }
            val all = parts.flatten()
            return if (all.size > MOST_STOPS) "${all.take(MOST_STOPS - 2).joinToString(" → ")} → … → ${all.last()}" else parts.joinToString(" · ") { it.joinToString(" → ") }
        }

    fun isPast(now: Instant) = end <= now

    companion object {
        private const val MOST_STOPS = 6
        /** The iPhone's and the Mac's rule too. */
        val LONGEST_STOP: Duration = Duration.ofHours(48)
        /** As far as anyone goes by train or car between two flights of one trip. */
        private const val GROUND_KM = 800.0
        /** Sources disagree by a few minutes. */
        private val OVERLAP: Duration = Duration.ofMinutes(15)

        private fun linked(a: Flight, b: Flight): Boolean {
            val gap = Duration.between(a.arrival.best, b.departure.best)
            return gap <= LONGEST_STOP && gap + OVERLAP >= Duration.ZERO && (a.arrival.airport.code == b.departure.airport.code || GeoMath.distanceKm(a.arrival.airport.coord, b.departure.airport.coord) <= GROUND_KM)
        }

        /** All of them, single flights too, the earliest first. */
        fun all(flights: List<Flight>, edits: TripEdits = TripEdits()): List<Trip> {
            val groups = mutableListOf<MutableList<Flight>>()
            val groupOf = mutableMapOf<String, Int>()
            // Flights come in order, so a trip that ended too long ago takes no more of them, and a long logbook stays quick.
            var open = listOf<Int>()
            for (leg in flights.filter { !it.isFriend && it.phase != FlightPhase.Cancelled }.sortedWith(compareBy({ it.departure.best }, { it.id }))) {
                open = open.filter { Duration.between(groups[it].last().arrival.best, leg.departure.best) <= LONGEST_STOP }
                val to = when {
                    leg.id in edits.splits -> null
                    edits.joins[leg.id] in groupOf -> groupOf[edits.joins[leg.id]]
                    else -> open.filter { linked(groups[it].last(), leg) && groups[it].last().isSample == leg.isSample }.minWithOrNull(
                        compareBy({ groups[it].last().arrival.airport.code != leg.departure.airport.code }, { Duration.between(groups[it].last().arrival.best, leg.departure.best) }),
                    )
                }
                val at = to ?: groups.size.also { groups += mutableListOf<Flight>() }
                groups[at] += leg
                groupOf[leg.id] = at
                open = (open + at).distinct()
            }
            return groups.map { legs -> Trip(legs, legs.firstNotNullOfOrNull { edits.names[it.id] }) }.sortedBy { it.start }
        }
    }
}
