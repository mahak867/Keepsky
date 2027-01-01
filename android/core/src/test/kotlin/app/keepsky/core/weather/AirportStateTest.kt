package app.keepsky.core.weather

import app.keepsky.core.flight.T0
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration

class AirportStateTest {
    private fun hold(kind: FaaProgram.Kind) = FaaProgram(kind, "JFK", null, null)
    private val fine = AirportWeather("", "VFR", 12.0, 8.0)

    @Test fun saysOnlyWhatIsKnown() {
        assertEquals(AirportState.Level.Unknown, AirportState.of(null, emptyList()).level)
        assertEquals("Weather is fine", AirportState.of(fine, emptyList()).words)
        assertEquals(AirportState.Level.Slow, AirportState.of(fine.copy(gustKt = 32.0), emptyList()).level)
        assertEquals("a thunderstorm stops the ramp", AirportState.Level.Stopped, AirportState.of(fine.copy(weather = "TSRA"), emptyList()).level)
    }

    @Test fun aHoldCountsMoreThanTheWeather() {
        assertEquals("Ground delay program", AirportState.of(fine.copy(weather = "TSRA"), listOf(hold(FaaProgram.Kind.GroundDelay))).words)
        assertEquals("the stop first", "Ground stop", AirportState.of(null, listOf(hold(FaaProgram.Kind.Departures), hold(FaaProgram.Kind.GroundStop))).words)
        assertEquals(AirportState.Level.Stopped, AirportState.of(null, listOf(hold(FaaProgram.Kind.Closure))).level)
    }

    @Test fun yoursAreTheStarredAndTheNextOnes() {
        val f = flight()
        val ends = listOf(f.departure.airport.code, f.arrival.airport.code)
        assertEquals(listOf("MAA") + ends, AirportState.yours(listOf("MAA"), listOf(f), T0 - hours(3)))
        assertEquals(ends.reversed(), AirportState.yours(listOf(ends[1]), listOf(f, f), T0 - hours(3)))
        assertEquals("flown ones go", emptyList<String>(), AirportState.yours(emptyList(), listOf(f), T0 + Duration.ofDays(3)))
    }
}
