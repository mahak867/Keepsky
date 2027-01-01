package app.keepsky.core.travel

import app.keepsky.core.flight.DEL
import app.keepsky.core.flight.JFK
import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.at
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import app.keepsky.core.flight.min
import app.keepsky.core.flight.T0
import app.keepsky.core.model.Coord
import app.keepsky.core.model.DelayForecast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration

class ArrivalTest {
    @Test fun `knows day from night, and when it turns`() {
        val london = LHR.coord
        assertTrue(Daylight.isLight(london, at("2026-06-21T12:00:00Z")))
        assertFalse(Daylight.isLight(london, at("2026-06-21T00:00:00Z")))
        // The almanac: sunset 20:21 and sunrise 03:43 UTC.
        val sets = Daylight.next(london, at("2026-06-21T12:00:00Z"), rising = false)!!
        assertEquals(0.0, Duration.between(at("2026-06-21T20:21:00Z"), sets).toMinutes().toDouble(), 5.0)
        val rises = Daylight.next(london, at("2026-06-21T00:00:00Z"), rising = true)!!
        assertEquals(0.0, Duration.between(at("2026-06-21T03:43:00Z"), rises).toMinutes().toDouble(), 5.0)
        assertNull("no night in the far north", Daylight.next(Coord(78.0, 15.0), at("2026-06-21T12:00:00Z"), rising = false))
    }

    @Test fun `jet lag goes the short way round`() {
        val west = JetLag.of(flight())
        assertEquals(-5.0, west.shiftHours, 0.0)
        assertEquals("West" to 3, west.direction to west.recoveryDays)
        val east = JetLag.of(flight(from = JFK, to = DEL, block = hours(14)))
        assertEquals("nine and a half hours on", 9.5, east.shiftHours, 0.0)
        assertEquals("East" to 10, east.direction to east.recoveryDays)
        val none = JetLag.of(flight(from = LHR, to = LHR))
        assertEquals(0 to 1, none.recoveryDays to none.tips.size)
    }

    @Test fun `a cabin with more room counts for more`() {
        assertEquals(515.0, Emissions.kgCo2(5540.0, null), 1.0)
        assertEquals(Emissions.kgCo2(5540.0, null) * 2.9, Emissions.kgCo2(5540.0, "Business"), 0.001)
    }

    @Test fun `the forecast carries a late start to the gate`() {
        val f = flight()
        val onTime = ArrivalForecast.of(f, T0 - hours(3))
        assertEquals(0, onTime.lateMinutes)
        assertEquals(f.arrival.best, onTime.gate)
        val late = ArrivalForecast.of(f.copy(forecast = DelayForecast(40, listOf(0.1, 0.1, 0.6, 0.2, 0.0), emptyList(), app.keepsky.core.model.Confidence.Low, T0)), T0 - hours(3))
        assertEquals(40, late.lateMinutes)
        assertEquals(onTime.air, late.air)
        val gone = f.copy(departure = f.departure.copy(actual = T0 + min(25)), arrival = f.arrival.copy(revised = f.arrival.scheduled + min(12)))
        assertEquals("once it is off, the airline's word", 12, ArrivalForecast.of(gone, T0 + hours(2)).lateMinutes)
    }

    @Test fun `hands the trip on to what runs there`() {
        val f = flight(from = DEL, to = LHR)
        assertEquals(listOf("Uber", "Ola", "Rapido"), TripLinks.rides(f, departed = false).map { it.name })
        assertEquals(listOf("Uber"), TripLinks.rides(f, departed = true).map { it.name })
        val to = TripLinks.rides(f, departed = false).first().url
        assertTrue(to, "pickup=my_location" in to && "dropoff%5Blatitude%5D=${"%.5f".format(java.util.Locale.ROOT, DEL.coord.lat)}" in to)
        assertTrue("pickup%5Blatitude%5D" in TripLinks.rides(f, departed = true).first().url)
        assertEquals("https://wa.me/?text=BA%20117%20%26%20more", TripLinks.whatsApp("BA 117 & more"))
        assertTrue(TripLinks.isCheckInTime(f, T0 - hours(30)))
        assertFalse(TripLinks.isCheckInTime(f, T0 - min(30)))
    }
}
