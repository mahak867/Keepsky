package app.keepsky.core.flight

import app.keepsky.core.geo.distanceKm
import app.keepsky.core.model.Aircraft
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import app.keepsky.core.model.TravelReason
import app.keepsky.core.model.Flight
import java.time.Duration
import org.junit.Test

class LogbookTest {
    private val plane = Aircraft(model = "Boeing 777")
    private val out = flight(id = "1").copy(aircraft = plane).arrival { copy(actual = scheduled + min(40)) }
    private val back = flight("BA 178", JFK, LHR, T0 + hours(72), hours(7), id = "2").copy(aircraft = plane).arrival { copy(actual = scheduled - min(12)) }
    private val typed = flight("AI 101", DEL, JFK, at("2025-03-01T20:00:00Z"), hours(15), FlightSource.Manual, id = "3").copy(airlineName = "")
    private val cancelled = flight(id = "4").reported(FlightPhase.Cancelled)
    private val ahead = flight(departs = T0 + hours(900), id = "5")
    private val now = T0 + hours(200)
    private val all = listOf(out, back, typed, cancelled, ahead)

    @Test fun `counts what was flown, once finished`() {
        val book = Logbook.of(all, now)
        assertEquals(listOf("2", "1", "3"), book.flights.map { it.id })
        assertEquals(3, book.count)
        assertEquals(out.distanceKm * 2 + typed.distanceKm, book.distanceKm, 0.001)
        assertEquals("less the taxiing at both ends", (8 + 7 + 15) * 60L - 3 * 24 + 40 - 12, book.airborne.toMinutes())
        assertEquals(listOf("JFK" to 3, "LHR" to 2, "DEL" to 1), book.airports.map { it.name to it.count })
        assertEquals(listOf("United States" to 3, "United Kingdom" to 2, "India" to 1), book.countries.map { it.name to it.count })
        assertEquals(listOf("Test Air" to 2, "BA" to 1), book.airlines.map { it.name to it.count })
        assertEquals("both ways are one route", Logbook.Entry("JFK–LHR", "New York–London", 2), book.routes.first())
        assertEquals("3", book.longest?.id)
        assertFalse(book.isSample)
    }

    @Test fun `delays come only from flights with reported times`() {
        val book = Logbook.of(all, now)
        assertEquals(2, book.timedFlights)
        assertEquals(40, book.totalDelayMinutes)
        assertEquals(20.0, book.averageDelayMinutes!!, 0.0)
        assertEquals(0.5, book.onTimeShare!!, 0.0)
        assertEquals(listOf("Boeing 777" to 2), book.aircraft.map { it.name to it.count })
        val typedOnly = Logbook.of(listOf(typed), now)
        assertNull(typedOnly.averageDelayMinutes)
        assertNull(typedOnly.onTimeShare)
    }

    @Test fun `a year goes by the local date you left`() {
        val newYear = flight(from = DEL, to = LHR, departs = at("2025-12-31T20:00:00Z"), id = "6")
        val flights = all + newYear
        assertEquals(listOf(2026, 2025), Logbook.years(flights, now))
        val book = Logbook.of(flights, now, 2026)
        assertEquals(listOf("2", "1", "6"), book.flights.map { it.id })
        assertEquals(listOf(1, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0), book.months)
        assertEquals(listOf(Logbook.YearCount(2025, 1), Logbook.YearCount(2026, 3)), Logbook.of(flights, now).years)
    }

    @Test fun `samples never mix with your own`() {
        val sample = flight(source = FlightSource.Sample, id = "s")
        assertEquals(listOf("1"), Logbook.of(listOf(sample, out), now).flights.map { it.id })
        val only = Logbook.of(listOf(sample, ahead), now)
        assertTrue(only.isSample)
        assertEquals(1, only.count)
        assertEquals(0, Logbook.of(emptyList(), now).count)
    }

    @Test fun countsLongWaitsPlanesAndReasons() {
        val a = flight(from = LHR, to = JFK).copy(reason = TravelReason.Business, aircraft = Aircraft("g-abcd", null, "Boeing 777"))
        fun after(f: Flight, wait: Duration) = flight(from = JFK, to = BOS).let { b ->
            val shift = Duration.between(b.departure.scheduled, f.arrival.best + wait)
            b.copy(departure = b.departure.copy(scheduled = b.departure.scheduled + shift), arrival = b.arrival.copy(scheduled = b.arrival.scheduled + shift), aircraft = Aircraft("G-ABCD", null, "Boeing 777"))
        }
        fun book(wait: Duration) = Logbook.of(listOf(a, after(a, wait)), T0 + Duration.ofDays(9))
        assertEquals(listOf("JFK" to Duration.ofHours(11)), book(Duration.ofHours(11)).layovers.map { it.airport.code to it.wait })
        assertEquals("an ordinary connection", 0, book(Duration.ofHours(3)).layovers.size)
        assertEquals("a stay", 0, book(Duration.ofHours(30)).layovers.size)
        assertEquals("one plane however it is written", listOf("G-ABCD" to 2), book(Duration.ofHours(3)).planes.map { it.name to it.count })
        assertEquals("without a reason it is personal", listOf(1, 1, 0), book(Duration.ofHours(3)).reasons.map { it.count })
    }
}
