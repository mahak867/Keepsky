package app.keepsky.ui.kit

import app.keepsky.core.data.AirlineDirectory
import app.keepsky.core.flight.FlightNumber
import app.keepsky.core.model.Flight

/** The names of the airlines people type most, by the two or three letter code in front of a flight number. */
object Airlines {
    /** Null for a code that isn't in the list, unless one of [yours] already flew under it. */
    fun name(flightNumber: String, yours: List<Flight> = emptyList()): String? {
        val code = FlightNumber.parse(flightNumber)?.airline ?: return null
        return AirlineDirectory.airline(code)?.name ?: yours.firstOrNull { it.airlineIata == code && it.airlineName.isNotBlank() }?.airlineName
    }
}
