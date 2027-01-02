package app.keepsky.core.weather

import app.keepsky.core.flight.T0
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import app.keepsky.core.flight.min
import app.keepsky.core.flight.reported
import app.keepsky.core.model.FlightPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapWeatherTest {
    private val f = flight()
    private fun say(code: String?) = MapWeather.over(f.departure.airport, AirportWeather("", weather = code, observed = T0 - min(20)), T0)?.words

    @Test fun `what falls there now, in words`() {
        assertEquals("Light rain in London", say("-RA BR"))
        assertEquals("Heavy snow in London", say("+SN"))
        assertEquals("Thunderstorm in London", say("TSRA"))
        assertEquals("Snow in London", say("RASN"))
        assertEquals("Drizzle in London", say("DZ"))
        assertEquals("Fog in London", say("FZFG"))
    }

    @Test fun `fair weather, rain nearby and rain that has passed show nothing`() {
        for (code in listOf(null, "", "BR", "HZ", "VCSH VCTS", "RERA")) assertNull(code, say(code))
        assertNull(MapWeather.over(f.departure.airport, AirportWeather("", weather = "RA", observed = T0 - hours(4)), T0))
    }

    @Test fun `a storm with rain is never light`() = assertEquals(0.7, MapWeather.read("-TSRA")!!.amount, 0.0)

    @Test fun `where the plane stands, then where it goes`() {
        assertNull("too far ahead", MapWeather.airport(f, T0 - hours(20)))
        assertEquals("LHR", MapWeather.airport(f, T0 - hours(3))?.code)
        assertEquals("JFK", MapWeather.airport(f.reported(FlightPhase.EnRoute), T0 + hours(2))?.code)
        assertEquals("JFK", MapWeather.airport(f.reported(FlightPhase.Landed), f.arrival.best + min(30))?.code)
        assertNull(MapWeather.airport(f.reported(FlightPhase.Arrived), f.arrival.best + hours(2)))
        assertNull(MapWeather.airport(f.reported(FlightPhase.Cancelled), T0 - hours(3)))
    }
}
