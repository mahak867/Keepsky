package app.keepsky.core.flight

import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TripBookTest {
    private val db = AirportDatabase.shared.value
    private fun leg(id: String, from: String, to: String, start: Int, length: Int = 8): Flight = flight().let {
        it.copy(id = id, departure = it.departure.copy(airport = db.airport(from)!!, scheduled = T0 + hours(start), revised = null), arrival = it.arrival.copy(airport = db.airport(to)!!, scheduled = T0 + hours(start + length), revised = null))
    }
    private val out = leg("a", "MAA", "DXB", 0, 4)
    private val on = leg("b", "DXB", "LHR", 7)
    private val back = leg("c", "LHR", "MAA", 24 * 10)
    private val all = listOf(back, on, out)
    private fun ids(edits: TripEdits = TripEdits(), flights: List<Flight> = all) = Trip.all(flights, edits).map { t -> t.legs.joinToString("") { it.id } }

    @Test fun `flights within two days of each other are one trip`() {
        assertEquals(listOf("ab", "c"), ids())
        val trip = Trip.all(all).first()
        assertEquals("Trip to London", trip.name)
        assertEquals("MAA → DXB → LHR", trip.route)
        assertEquals(hours(15), trip.doorToDoor)
        assertEquals(listOf(hours(3)), trip.stops.map { it.time })
    }

    @Test fun `nobody is in two places, and a far airport is another trip`() {
        assertEquals(listOf("a", "x"), ids(flights = listOf(out, leg("x", "DXB", "LHR", 1))))
        assertEquals(listOf("a", "x"), ids(flights = listOf(out, leg("x", "SIN", "LHR", 20))))
        assertEquals("by train", listOf("ax"), ids(flights = listOf(leg("a", "MAA", "LHR", 0), leg("x", "CDG", "JFK", 30))))
        assertEquals(listOf("b"), ids(flights = listOf(on, out.copy(phase = FlightPhase.Cancelled))))
    }

    @Test fun `joining, splitting and naming last, and can be taken back`() {
        val (first, second) = Trip.all(all)
        val joined = TripEdits().join(second, first)
        assertEquals(listOf("abc"), ids(joined))
        val round = Trip.all(all, joined).single()
        assertEquals("a round trip goes to its farthest place", "Trip to London", round.name)
        val named = joined.rename(round, "  Summer  ")
        assertEquals("Summer", Trip.all(all, named).single().name)
        assertEquals("a", named.names.keys.single())
        assertEquals(listOf("a", "b", "c"), ids(TripEdits().split(on)))
        assertEquals(listOf("ab", "c"), ids(named.reset(round)))
        assertEquals("Trip to London", Trip.all(all, named.rename(round, " ")).single().name)
        assertEquals("the one it was joined to is gone", listOf("b", "c"), ids(joined.copy(joins = mapOf("c" to "gone")), listOf(on, back)))
    }

    @Test fun `a logbook of thousands is quick`() {
        val many = (0 until 5000).map { leg("f$it", if (it % 2 == 0) "MAA" else "LHR", if (it % 2 == 0) "LHR" else "MAA", it * 30) }
        val began = System.nanoTime()
        assertEquals(1, Trip.all(many).size)
        assertTrue(System.nanoTime() - began < 2_000_000_000)
    }
}
