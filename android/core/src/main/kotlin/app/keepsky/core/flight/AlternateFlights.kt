package app.keepsky.core.flight

import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import java.time.Duration
import java.time.Instant

/** One line of an airport's departures board. */
data class BoardRow(
    val number: String,
    val airline: String,
    val to: Airport,
    val scheduled: Instant,
    val revised: Instant? = null,
    /** The data source's own word for how the flight stands. */
    val status: String = "",
    val gate: String? = null,
) {
    val best: Instant get() = revised ?: scheduled

    val statusLabel: String
        get() = when (status.lowercase()) {
            "expected" -> tr("Expected")
            "delayed" -> tr("Delayed")
            "checkin" -> tr("Check-in open")
            "boarding" -> tr("Boarding")
            "gateclosed" -> tr("Gate closed")
            "departed" -> tr("Departed")
            "enroute" -> tr("En route")
            "approaching" -> tr("Approaching")
            "arrived" -> tr("Arrived")
            "canceled", "cancelled", "canceleduncertain" -> tr("Cancelled")
            "diverted" -> tr("Diverted")
            else -> status
        }
}

/** Other nonstop flights on your route, for when yours is cancelled or very late. */
object AlternateFlights {
    /** Minutes late from which other flights are worth showing. */
    const val MINIMUM_DELAY = 120
    /** How far ahead the departures board is searched. */
    const val SEARCH_HOURS = 12
    /** Anything leaving sooner can't be reached any more. */
    private val minimumLead: Duration = Duration.ofMinutes(30)
    private val gone = setOf("departed", "enroute", "approaching", "arrived", "diverted", "gateclosed", "canceled", "cancelled", "canceleduncertain")

    data class Option(
        val row: BoardRow,
        /** Your ticket's airline, usually the easiest move. */
        val sameAirline: Boolean,
        /** How much sooner than your late flight this one leaves; null when yours is cancelled. */
        val minutesEarlier: Int?,
    )

    sealed interface Answer {
        data class Found(val options: List<Option>) : Answer
        data class Failed(val problem: FlightProblem) : Answer
    }

    fun applies(f: Flight, phase: FlightPhase): Boolean = !f.isFriend && !f.isSample &&
        (phase == FlightPhase.Cancelled || !phase.hasDeparted && !phase.isFinished && f.departure.delayMinutes >= MINIMUM_DELAY)

    /** Soonest first. One plane sold under several numbers is one flight, and for a late flight only those that leave before it are kept. */
    fun options(f: Flight, cancelled: Boolean, departures: List<BoardRow>, now: Instant, limit: Int = 5): List<Option> {
        val mine = setOfNotNull(f.number, f.operatingNumber).map(FlightNumber::compact)
        val yours = f.departure.best.takeUnless { cancelled }
        val times = HashSet<Instant>()
        return departures.sortedBy { it.best }.asSequence()
            .filter { it.to.code == f.arrival.airport.code && FlightNumber.compact(it.number) !in mine && it.status.lowercase() !in gone && it.best >= now + minimumLead }
            .filter { yours == null || it.best < yours }
            .filter { times.add(it.scheduled) }
            .take(limit)
            .map { row -> Option(row, airline(row.number) == airline(f.number), yours?.let { Math.round(Duration.between(row.best, it).seconds / 60.0).toInt() }) }
            .toList()
    }

    /** "6E" from "6E2134". */
    fun airline(number: String): String = FlightNumber.parse(number)?.airline ?: number.uppercase().filterNot(Char::isWhitespace).take(2)
}
