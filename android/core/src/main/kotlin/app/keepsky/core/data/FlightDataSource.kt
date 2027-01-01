package app.keepsky.core.data

import app.keepsky.core.flight.BoardRow
import app.keepsky.core.flight.FlightProblem
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.model.Inbound
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Somewhere flight details come from. Every call throws [FlightDataException] when it has no answer. */
interface FlightDataSource {
    /** Shown to the reader: "AeroDataBox". */
    val name: String
    val isSample: Boolean

    /** Every leg flown under [number] that leaves on [day], by the local date at its departure airport. Earliest first. */
    suspend fun flights(number: String, day: LocalDate): List<Flight>
    suspend fun refresh(flight: Flight): Flight
    /** The flight that brings the plane, or null when that isn't known. */
    suspend fun inbound(flight: Flight): Inbound?
    /** What leaves from [airport] in the hours after [from], at most twelve. */
    suspend fun departures(airport: Airport, from: Instant, hours: Int): List<BoardRow> = throw FlightDataException(Problems.notFound())
    /** One small request: whether lookups are switched on there. */
    suspend fun isOn(): Boolean = true
}

class FlightDataException(val problem: FlightProblem) : Exception(problem.message)

/** The words for each way a lookup can fail. */
internal object Problems {
    fun offline() = FlightProblem(FlightProblem.Kind.Offline, tr("You're offline. Keepsky will update your flights when you're back online."))
    fun unreachable() = FlightProblem(FlightProblem.Kind.Offline, tr("Keepsky couldn't reach the flight-data service. Check your connection and try again."))
    fun timedOut() = FlightProblem(FlightProblem.Kind.Offline, tr("The flight-data service took too long to answer. Try again in a moment."))
    fun off() = FlightProblem(FlightProblem.Kind.Off, tr("Keepsky can't look flights up right now. You can enter the times from your ticket."))
    /** Everyone's lookups for the month are used. */
    fun usedUp(until: Instant) = FlightProblem(
        FlightProblem.Kind.OverLimit, tr("Keepsky has used up this month's flight lookups. They come back on %@. Until then, enter the times from your ticket.", Fmt.day(until, ZoneId.systemDefault())), until,
    )
    /** This phone's share of them is used. */
    fun shareUsed(until: Instant) = FlightProblem(
        FlightProblem.Kind.OverLimit, tr("You've reached your share of flight lookups. You can look flights up again from %@. Until then, enter the times from your ticket.", Fmt.day(until, ZoneId.systemDefault())), until,
    )
    fun overLimit() = FlightProblem(FlightProblem.Kind.OverLimit, tr("The flight-data service's rate limit was reached. Try again in a minute."))
    fun notFound() = FlightProblem(FlightProblem.Kind.NotFound, tr("No flight found for that number and date."))
    fun badNumber() = FlightProblem(FlightProblem.Kind.NotFound, tr("Enter an airline code and number, like BA 117"))
    fun server() = FlightProblem(FlightProblem.Kind.Server, tr("The flight-data service isn't answering right now. Keepsky will try again shortly."))
    fun unreadable() = FlightProblem(FlightProblem.Kind.Server, tr("The flight-data service sent an answer Keepsky couldn't read. Try again in a few minutes."))
    fun unexpected() = FlightProblem(FlightProblem.Kind.Server, tr("Something went wrong getting flight data. Try again in a few minutes."))
}
