package app.keepsky.core.travel

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.i18n.sentences
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import java.time.Duration
import java.time.Instant

/** A change of planes, step by step: how long it takes against how long you have. */
data class ConnectionPlan(
    val first: Flight,
    val next: Flight,
    /** Below zero when the first flight now lands after the next one leaves. */
    val layoverMinutes: Int,
    /** A rough minimum for this airport, not the airline's own. */
    val minimumConnection: Int,
    val steps: List<Step>,
    val neededMinutes: Int,
    val marginMinutes: Int,
    val rating: Rating,
    val differentAirport: Boolean,
) {
    data class Step(val kind: Kind, val title: String, val minutes: Int)

    enum class Kind { Aircraft, Passport, Bags, Customs, Security, Road, Terminal, Walk, Doors }

    enum class Rating {
        Relaxed, Normal, Tight, Risky;

        val label: String
            get() = when (this) {
                Relaxed -> tr("Relaxed")
                Normal -> tr("Normal")
                Tight -> tr("Tight")
                Risky -> tr("Risky")
            }

        /** The rating as a phrase, so languages can order noun and adjective themselves. */
        val connectionLabel: String
            get() = when (this) {
                Relaxed -> tr("Relaxed connection")
                Normal -> tr("Normal connection")
                Tight -> tr("Tight connection")
                Risky -> tr("Risky connection")
            }
    }

    /** "XX 3 arrives at gate 8 (Terminal 4). XX 5 leaves from gate 31." */
    val gatesSentence: String
        get() {
            val a = first.arrival
            val d = next.departure
            val arrives = a.gate?.let { tr("%@ arrives at gate %@", first.number, it) } ?: tr("%@ arrives at a gate not published yet", first.number)
            val leaves = d.gate?.let { tr("%@ leaves from gate %@", next.number, it) } ?: tr("%@ leaves from a gate not published yet", next.number)
            fun terminal(t: String?) = t?.let { " (" + tr("Terminal %@", it) + ")" }.orEmpty()
            return sentences(listOf(arrives + terminal(a.terminal), leaves + terminal(d.terminal)))
        }
}

object Connections {
    private val usStyle = setOf("United States", "Canada")

    /** Flights that still count for a change of planes: yours until three hours after they reach the gate. */
    fun active(flights: List<Flight>, now: Instant): List<Flight> = flights.filter { it.arrival.best > now - Duration.ofHours(3) }

    /**
     * Each flight with the next one out of the airport or city it lands in, within a day. Other trips can sit in between
     * in the list, so this looks past the neighbouring flight.
     */
    fun plans(flights: List<Flight>, citizenship: String = "", miles: Boolean = false): List<ConnectionPlan> {
        val mine = flights.filter { it.phase != FlightPhase.Cancelled }.sortedBy { it.departure.scheduled }
        val used = mutableSetOf<String>()
        return mine.mapIndexedNotNull { i, a ->
            // A diverted flight doesn't reach the airport its connection leaves from.
            if (a.phase == FlightPhase.Diverted) return@mapIndexedNotNull null
            val b = mine.drop(i + 1).firstOrNull { b ->
                if (b.id in used || b.isSample != a.isSample) return@firstOrNull false
                val gap = Duration.between(a.arrival.best, b.departure.best)
                val from = a.arrival.airport
                val out = b.departure.airport
                gap > Duration.ofHours(-1) && gap < Duration.ofHours(24) && (from.code == out.code || from.city.isNotEmpty() && from.city == out.city)
            } ?: return@mapIndexedNotNull null
            used += b.id
            plan(a, b, citizenship, miles)
        }
    }

    fun rate(layover: Int, minimum: Int, margin: Int): ConnectionPlan.Rating = when {
        layover < minimum || margin < 0 -> ConnectionPlan.Rating.Risky
        margin < 15 -> ConnectionPlan.Rating.Tight
        margin < 45 -> ConnectionPlan.Rating.Normal
        else -> ConnectionPlan.Rating.Relaxed
    }

    fun plan(a: Flight, b: Flight, citizenship: String = "", miles: Boolean = false): ConnectionPlan {
        val hub = a.arrival.airport
        val arrivingFromAbroad = a.departure.airport.country != hub.country
        val leavingAbroad = b.arrival.airport.country != hub.country
        val citizen = citizenship.isNotBlank() && citizenship.trim().equals(hub.country, ignoreCase = true)
        val differentAirport = hub.code != b.departure.airport.code
        val steps = buildList {
            fun step(kind: ConnectionPlan.Kind, title: String, minutes: Int) = add(ConnectionPlan.Step(kind, title, minutes))
            step(ConnectionPlan.Kind.Aircraft, tr("Leave the aircraft"), if (a.aircraft?.isWidebody == true) 15 else 10)
            if (arrivingFromAbroad && (hub.country in usStyle || !leavingAbroad)) {
                step(ConnectionPlan.Kind.Passport, if (citizen) tr("Passport control (citizen lanes / e-gates)") else tr("Passport control"), if (citizen) 12 else 30)
                if (hub.country in usStyle) step(ConnectionPlan.Kind.Bags, tr("Collect bags, customs, and recheck"), 25)
                else step(ConnectionPlan.Kind.Customs, tr("Customs"), 5)
                step(ConnectionPlan.Kind.Security, tr("Transfer security screening"), 15)
            } else if (arrivingFromAbroad) {
                step(ConnectionPlan.Kind.Security, tr("Transfer security screening"), if (hub.country == "United Kingdom") 20 else 12)
            }
            val t1 = a.arrival.terminal
            val t2 = b.departure.terminal
            if (differentAirport) {
                val km = GeoMath.distanceKm(hub.coord, b.departure.airport.coord)
                step(ConnectionPlan.Kind.Road, tr("Travel to %@ (%@) and check in again", b.departure.airport.code, Fmt.distance(km, miles)), (km * 2.2).toInt() + 60)
            } else if (t1 != null && t2 != null && t1 != t2) {
                step(ConnectionPlan.Kind.Terminal, tr("Change from Terminal %@ to Terminal %@", t1, t2), 20)
            } else {
                step(ConnectionPlan.Kind.Walk, tr("Walk to gate %@", b.departure.gate.orEmpty()).trim(), 10)
            }
            step(ConnectionPlan.Kind.Doors, tr("Boarding closes"), 15)
        }
        val layover = (Duration.between(a.arrival.best, b.departure.best).seconds / 60).toInt()
        val needed = steps.sumOf { it.minutes }
        val minimum = minimumConnection(hub, arrivingFromAbroad || leavingAbroad)
        return ConnectionPlan(a, b, layover, minimum, steps, needed, layover - needed, rate(layover, minimum, layover - needed), differentAirport)
    }

    /** When the doors of the next flight close, while that is still something to hurry for. */
    fun doorsClose(plan: ConnectionPlan, now: Instant): Instant? =
        FlightClock.doorsClose(plan.next).takeIf { now < it && now > plan.first.arrival.best - Duration.ofHours(1) }

    /** Minutes, within a country and across a border. */
    private val minimums = mapOf(
        "LHR" to (60 to 90), "CDG" to (60 to 90), "FRA" to (45 to 45), "AMS" to (40 to 50), "JFK" to (60 to 90), "LAX" to (60 to 90),
        "ORD" to (50 to 90), "ATL" to (45 to 75), "DFW" to (45 to 75), "DXB" to (75 to 75), "DOH" to (45 to 60), "SIN" to (60 to 60),
        "HKG" to (60 to 60), "NRT" to (60 to 90), "HND" to (60 to 90), "IST" to (60 to 60), "MUC" to (30 to 45), "ZRH" to (40 to 40),
        "SFO" to (45 to 90), "EWR" to (45 to 90), "IAH" to (45 to 75), "DEN" to (40 to 75), "YYZ" to (60 to 90), "SYD" to (60 to 90),
        "DEL" to (60 to 120), "BOM" to (75 to 120), "BLR" to (60 to 120), "ICN" to (60 to 60), "MAD" to (45 to 60), "FCO" to (45 to 60),
    )

    /** Rough minimum connection time in minutes for an airport. */
    fun minimumConnection(at: Airport, international: Boolean): Int =
        minimums[at.iata]?.let { if (international) it.second else it.first } ?: if (international) 75 else 45
}
