package app.keepsky.core.travel

import app.keepsky.core.flight.airport
import app.keepsky.core.flight.arrival
import app.keepsky.core.flight.departure
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import app.keepsky.core.flight.min
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import java.time.Instant
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

private fun place(code: String, country: String = "IN", city: String = code, lat: Double = 0.0, lon: Double = 0.0) =
    airport(code, lat, lon, "Asia/Kolkata", city, country)

private val start: Instant = Instant.ofEpochSecond(1_780_000_000)

private fun leg(number: String, from: Airport, to: Airport, inMinutes: Int, block: Int = 120, source: FlightSource = FlightSource.Live): Flight =
    flight(number, from, to, start + min(inMinutes), min(block), source, id = number)

private fun leg(number: String, from: String, to: String, inMinutes: Int) = leg(number, place(from), place(to), inMinutes)

private fun List<ConnectionPlan>.pairs() = map { "${it.first.number}>${it.next.number}" }

class ConnectionsTest {
    @Test fun pairsNeighbouringLegs() =
        assertEquals(listOf("TT 1>TT 2"), Connections.plans(listOf(leg("TT 1", "BLR", "DEL", 0), leg("TT 2", "DEL", "BOM", 210))).pairs())

    @Test fun findsTheConnectionWhenAnotherTripSitsInBetween() {
        val flights = listOf(leg("TT 1", "BLR", "DEL", 0), leg("XX 9", "BOM", "GOI", 60), leg("TT 2", "DEL", "BOM", 210))
        assertEquals(listOf("TT 1>TT 2"), Connections.plans(flights).pairs())
    }

    @Test fun ignoresFlightsFromOtherAirportsOrDaysLater() {
        val flights = listOf(leg("TT 1", "BLR", "DEL", 0), leg("TT 2", "BOM", "DEL", 180), leg("TT 3", "DEL", "BOM", 1800))
        assertTrue(Connections.plans(flights).isEmpty())
    }

    @Test fun eachFlightIsTheNextLegOfOnlyOneConnection() {
        val flights = listOf(leg("TT 1", "BLR", "DEL", 0), leg("TT 4", "MAA", "DEL", 30), leg("TT 2", "DEL", "BOM", 240))
        assertEquals(listOf("TT 1>TT 2"), Connections.plans(flights).pairs())
    }

    @Test fun sampleTripsNeverConnectToYourOwn() {
        val flights = listOf(leg("TT 1", place("BLR"), place("DEL"), 0, source = FlightSource.Sample), leg("TT 2", "DEL", "BOM", 210))
        assertTrue(Connections.plans(flights).isEmpty())
    }

    @Test fun aCancelledOrDivertedFlightHasNoConnection() {
        val a = leg("TT 1", "BLR", "DEL", 0)
        val b = leg("TT 2", "DEL", "BOM", 210)
        assertTrue(Connections.plans(listOf(a.copy(phase = FlightPhase.Diverted), b)).isEmpty())
        assertTrue(Connections.plans(listOf(a, b.copy(phase = FlightPhase.Cancelled))).isEmpty())
    }

    // The steps, as the iPhone's TodayTripTests and GateWalkTests have them

    private val sfo = place("SFO", "United States")
    private val ord = place("ORD", "United States")
    private val bos = place("BOS", "United States")
    private val jfk = place("JFK", "United States", "New York", 40.6398, -73.7789)
    private val lga = place("LGA", "United States", "New York", 40.7772, -73.8726)
    private val lhr = place("LHR", "United Kingdom")
    private val dxb = place("DXB", "United Arab Emirates")
    private val nrt = place("NRT", "Japan")

    private fun change(from: Airport, hub: Airport, to: Airport, layover: Int, out: Airport = hub, citizenship: String = ""): ConnectionPlan =
        Connections.plan(leg("HY 1", from, hub, 0, 240), leg("HY 2", out, to, 240 + layover, 180), citizenship)

    @Test fun withinACountryItIsTheAircraftTheWalkAndTheDoors() {
        val p = change(sfo, ord, bos, 95)
        assertEquals(35, p.neededMinutes)
        assertEquals(95, p.layoverMinutes)
        assertEquals(60, p.marginMinutes)
        assertEquals(ConnectionPlan.Rating.Relaxed, p.rating)
        assertEquals("Walk to gate", p.steps[1].title)
    }

    @Test fun theRatingFollowsTheMarginAndTheMinimum() {
        assertEquals(ConnectionPlan.Rating.Relaxed, Connections.rate(90, 60, 45))
        assertEquals(ConnectionPlan.Rating.Normal, Connections.rate(90, 60, 15))
        assertEquals(ConnectionPlan.Rating.Tight, Connections.rate(90, 60, 14))
        assertEquals(ConnectionPlan.Rating.Risky, Connections.rate(90, 60, -1))
        assertEquals(ConnectionPlan.Rating.Risky, Connections.rate(59, 60, 50))
    }

    @Test fun bordersAddTheirSteps() {
        assertEquals(105, change(lhr, jfk, bos, 120).neededMinutes)
        assertEquals(87, change(lhr, jfk, bos, 120, citizenship = "united states").neededMinutes)
        assertEquals(47, change(lhr, dxb, nrt, 120).neededMinutes)
        assertEquals(55, change(dxb, lhr, nrt, 120).neededMinutes)
    }

    @Test fun terminalsAndAirportsAddTheirs() {
        val a = leg("HY 1", sfo, ord, 0, 240).arrival { copy(terminal = "1") }
        val b = leg("HY 2", ord, bos, 360, 180).departure { copy(terminal = "3") }
        assertEquals(45, Connections.plan(a, b).neededMinutes)
        val p = change(sfo, jfk, bos, 120, out = lga)
        assertTrue(p.differentAirport)
        assertTrue(p.neededMinutes > 60 + 25)
        assertTrue("LGA" in p.steps[1].title)
        assertEquals("same city, another airport", listOf("HY 1>HY 2"), Connections.plans(listOf(p.first, p.next)).pairs())
    }

    @Test fun landingAfterTheNextOneLeavesIsBelowZero() {
        val a = leg("TT 1", "BLR", "DEL", 0).arrival { copy(revised = scheduled + min(120)) }
        val p = Connections.plans(listOf(a, leg("TT 2", "DEL", "BOM", 210))).single()
        assertEquals(-30, p.layoverMinutes)
        assertEquals(ConnectionPlan.Rating.Risky, p.rating)
    }

    @Test fun saysWhichGatesWhenTheyAreKnown() {
        val a = leg("TT 1", "BLR", "DEL", 0).arrival { copy(gate = "C18", terminal = "3") }
        val p = Connections.plan(a, leg("TT 2", "DEL", "BOM", 210))
        assertEquals("TT 1 arrives at gate C18 (Terminal 3). TT 2 leaves from a gate not published yet.", p.gatesSentence)
    }

    @Test fun doorsCountDownOnlyAroundTheChange() {
        val p = change(sfo, ord, bos, 95)
        val lands = p.first.arrival.best
        assertNull(Connections.doorsClose(p, lands - hours(2)))
        assertEquals(p.next.departure.best - min(10), Connections.doorsClose(p, lands))
        assertNull(Connections.doorsClose(p, p.next.departure.best))
    }

    @Test fun minimumsAreForTheAirportOrAGuess() {
        assertEquals(90, Connections.minimumConnection(lhr, true))
        assertEquals(60, Connections.minimumConnection(lhr, false))
        assertEquals(75, Connections.minimumConnection(place("XXX"), true))
    }
}
