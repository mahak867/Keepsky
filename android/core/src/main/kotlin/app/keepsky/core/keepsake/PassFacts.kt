package app.keepsky.core.keepsake

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.sentences
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import java.time.Instant
import kotlin.math.abs

/**
 * What the keepsake pass says. It is a souvenir and says so: no name, no booking code, nothing a scanner could read.
 * The seat isn't here at all, so it can't reach a picture that is shared.
 */
data class PassFacts(
    val number: String,
    val airline: String,
    val sample: Boolean,
    val from: End,
    val to: End,
    val cells: List<Cell>,
    val stub: Cell,
    /** The flight was cancelled or diverted. */
    val stopped: Boolean,
    /** 0 to 1 along the way, gate to gate; null when it isn't flying. */
    val along: Double?,
    val stamp: Stamp?,
    val light: WindowLight,
) {
    /** [was] is the time in the timetable, when the flight is off it by five minutes or more. */
    data class End(val code: String, val city: String, val time: String, val was: String?)
    data class Cell(val name: String, val value: String)
    data class Stamp(val code: String, val day: String)

    /** What TalkBack reads for the picture. */
    val spoken: String
        get() {
            val flight = tr("Keepsake pass for %@, %@ to %@. Leaves %@, arrives %@.", number, from.city, to.city, from.time, to.time)
            return sentences(listOf(flight) + (cells + stub).map { "${it.name}: ${it.value}" } + notice)
        }

    companion object {
        val notice: String get() = tr("A keepsake from Keepsky. Not valid for travel.")

        fun of(f: Flight, now: Instant): PassFacts {
            val phase = FlightClock.phase(f, now)
            val out = f.departure
            val into = f.arrival
            val end = f.divertedTo ?: into.airport
            fun at(name: String, at: Instant, airport: Airport) = Cell(name, Fmt.time(at, airport.zone))
            val stub = when (phase) {
                FlightPhase.Cancelled -> Cell(tr("This flight"), tr("Cancelled"))
                FlightPhase.Diverted -> Cell(tr("This flight"), tr("Diverted"))
                FlightPhase.Boarding -> at(tr("Doors close"), FlightClock.doorsClose(f), out.airport)
                FlightPhase.GateClosed, FlightPhase.TaxiOut -> at(tr("Takes off"), FlightClock.takeoff(f), out.airport)
                FlightPhase.EnRoute -> at(tr("Lands"), FlightClock.landing(f), end)
                FlightPhase.Landed -> at(tr("At the gate"), into.best, end)
                FlightPhase.Arrived -> at(tr("Arrived"), into.best, end)
                else -> at(tr("Boards about"), FlightClock.boardingStart(f), out.airport)
            }
            val gone = phase.hasDeparted && phase != FlightPhase.Diverted
            val side = if (gone) into else out
            fun known(value: String?) = value?.ifBlank { null } ?: tr("To come")
            val stopped = phase == FlightPhase.Cancelled || phase == FlightPhase.Diverted
            return PassFacts(
                number = f.number, airline = f.airlineName, sample = f.isSample,
                from = end(out, out.airport), to = end(into, end),
                cells = listOfNotNull(
                    Cell(tr("Date"), Fmt.shortDay(out.best, out.airport.zone)), Cell(tr("Terminal"), known(side.terminal)), Cell(tr("Gate"), known(side.gate)),
                    into.baggageBelt?.takeIf { gone && it.isNotBlank() }?.let { Cell(tr("Belt"), it) },
                ),
                stub = stub, stopped = stopped,
                along = if (stopped) null else FlightClock.gateProgress(f, now),
                stamp = if (phase == FlightPhase.Arrived) Stamp(end.code, Fmt.dayYear(into.best, end.zone)) else null,
                light = WindowLight.of(f, now),
            )
        }

        private fun end(e: Endpoint, airport: Airport): End {
            val time = Fmt.time(e.best, airport.zone)
            val was = Fmt.time(e.scheduled, airport.zone)
            return End(airport.code, airport.place, time, was.takeIf { abs(e.delayMinutes) >= 5 && it != time })
        }
    }
}
