package app.keepsky.core.weather

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import java.time.Instant

/** How an airport is doing, from the two that say so without a plan: its weather report and, in the US, the FAA. */
data class AirportState(val level: Level, val words: String) {
    enum class Level { Unknown, Fine, Slow, Stopped }

    companion object {
        fun of(weather: AirportWeather?, holds: List<FaaProgram>): AirportState {
            val stop = holds.firstOrNull { it.kind == FaaProgram.Kind.GroundStop || it.kind == FaaProgram.Kind.Closure }
            val concern = weather?.concerns?.firstOrNull()
            return when {
                stop != null -> AirportState(Level.Stopped, stop.label)
                holds.isNotEmpty() -> AirportState(Level.Slow, holds.first().label)
                concern != null -> AirportState(if (weather.severity >= 0.5) Level.Stopped else Level.Slow, concern)
                // Good weather is all that is known then, so that is all it says.
                weather != null -> AirportState(Level.Fine, tr("Weather is fine"))
                else -> AirportState(Level.Unknown, tr("No report yet"))
            }
        }

        /** The ones you starred, then those on your flights to come, soonest first. */
        fun yours(starred: List<String>, flights: List<Flight>, now: Instant): List<String> =
            (starred + flights.filter { !FlightClock.phase(it, now).isFinished }.sortedBy { it.departure.best }.flatMap { listOf(it.departure.airport.code, it.arrival.airport.code) }).distinct()
    }
}
