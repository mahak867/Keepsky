package app.keepsky.core.travel

import app.keepsky.core.flight.JFK
import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.T0
import app.keepsky.core.flight.flight
import app.keepsky.core.model.Coord
import app.keepsky.core.store.Clock
import app.keepsky.core.store.MemoryFileStore
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import kotlin.math.cos

class AirportGuideTest {
    private val gate = Coord(51.47, -0.45)
    private fun east(metres: Double) = Coord(gate.lat, gate.lon + metres / (111_320 * cos(Math.toRadians(gate.lat))))
    private fun place(kind: GuidePlace.Kind, name: String?, metres: Double, terminal: String? = null, airside: Boolean? = null) = east(metres).let { GuidePlace(kind, name, it.lat, it.lon, terminal, airside = airside) }
    private val b36 = place(GuidePlace.Kind.Gate, "B36", 0.0, "5")
    private val leaving = AirportStop(AirportStop.Role.Departure, LHR, "5", "B36")

    @Test fun gatesAreFoundHoweverTheyAreWritten() {
        val all = listOf(place(GuidePlace.Kind.Gate, "A06;A07", 0.0, "A"), place(GuidePlace.Kind.Gate, "12", 10.0, "B"), place(GuidePlace.Kind.Gate, "12", 20.0, "C"), b36)
        fun at(g: String, t: String?) = Gates.find(g, t, all)?.let { all.indexOf(it) }
        assertEquals(0, at("A7", null)); assertEquals(0, at("7", "A")); assertEquals(0, at("Gate A07", "Terminal A"))
        assertEquals(1, at("B12", null)); assertEquals("the one in your terminal", 2, at("12", "C"))
        assertEquals(3, at("B36", "T5")); assertNull(at("99", "5"))
        assertTrue(Gates.sameTerminal("Terminal 5", "T5")); assertFalse(Gates.sameTerminal(null, null))
    }

    @Test fun readsWhatTheMapSays() {
        val text = """{"elements":[{"type":"node","id":1,"lat":51.4,"lon":-0.4,"tags":{"aeroway":"gate","ref":"B36","terminal":"5"}},
            {"type":"way","id":2,"center":{"lat":51.41,"lon":-0.41},"tags":{"aeroway":"terminal","name":"Terminal 5"}},
            {"type":"node","id":3,"lat":51.4,"lon":-0.4,"tags":{"amenity":"cafe","name":"Example Coffee","airside":"yes","opening_hours":"24/7","level":"2"}},
            {"type":"node","id":3,"lat":51.4,"lon":-0.4,"tags":{"amenity":"cafe"}},{"type":"node","id":4,"lat":51.4,"lon":-0.4,"tags":{"amenity":"charging_station"}},
            {"type":"node","id":5,"lat":51.4,"lon":-0.4,"tags":{"aeroway":"lounge","operator":"Example Air"}},{"type":"node","id":6,"tags":{"room":"prayer"}}]}"""
        val read = OpenAirportMap.read(text)!!
        assertEquals("car chargers, doubles and places without a place stay out", listOf("B36", "Terminal 5", "Example Coffee", "Example Air"), read.map { it.name })
        assertEquals("Food and drink · Level 2 · Open 24 hours", AirportGuide.of(leaving, read).places.first { it.place.name == "Example Coffee" }.detail)
        assertNull("out of time is no answer", OpenAirportMap.read("""{"remark":"runtime error: Query timed out","elements":[]}"""))
        assertNull(OpenAirportMap.read("<html>busy</html>")); assertEquals(0, OpenAirportMap.read("""{"elements":[]}""")!!.size)
    }

    @Test fun theNearestYouCanGetToComesFirst() {
        val all = listOf(
            b36, place(GuidePlace.Kind.Terminal, "Terminal 5", 300.0), place(GuidePlace.Kind.Food, "Near but before security", 50.0, airside = false), place(GuidePlace.Kind.Food, "Example Coffee", 200.0),
            place(GuidePlace.Kind.Food, "example coffee", 215.0), place(GuidePlace.Kind.Lounge, "Other terminal", 20.0, "3"), place(GuidePlace.Kind.Quiet, null, 400.0),
        )
        val g = AirportGuide.of(leaving, all)
        assertEquals(listOf("Example Coffee", "Prayer or quiet room", "Near but before security", "Other terminal"), g.places.map { it.place.title })
        assertEquals(listOf("Example Coffee", "Prayer or quiet room", "Other terminal"), g.picks().map { it.place.title })
        assertEquals("300 m and the corners on the way", "About 6 min walk from security to gate B36", g.walkLine)
        assertNull(g.note)
        assertEquals("Gate C9 isn't on OpenStreetMap, so walks are measured from the middle of the terminal.", AirportGuide.of(leaving.copy(gate = "C9"), all).note)
        assertEquals("landing there you are outside anyway", "Near but before security", AirportGuide.of(leaving.copy(role = AirportStop.Role.Arrival), all).places.first().place.title)
    }

    @Test fun aChangeOfPlanesIsTimedFromGateToGate() {
        val far = place(GuidePlace.Kind.Gate, "1", 2_000.0, "3")
        val stop = AirportStop(AirportStop.Role.Connection, LHR, "5", "B36", "3", "1")
        val walk = AirportGuide.of(stop, listOf(b36, far)).walk!!
        assertTrue(walk.likelyTrain && walk.terminalChange); assertEquals(6 + 12 + 5, walk.minutes)
        val a = flight(from = JFK, to = LHR)
        val b = flight(from = LHR, to = JFK).let { f -> Duration.between(f.departure.scheduled, a.arrival.best + Duration.ofMinutes(100)).let { d -> f.copy(id = "b", departure = f.departure.copy(scheduled = f.departure.scheduled + d), arrival = f.arrival.copy(scheduled = f.arrival.scheduled + d)) } }
        val plan = Connections.plan(a, b); val timed = plan.walking(walk)
        assertEquals(plan.neededMinutes - plan.steps.first { it.kind == ConnectionPlan.Kind.Walk }.minutes + 23, timed.neededMinutes)
        assertEquals(timed.layoverMinutes - timed.neededMinutes, timed.marginMinutes)
        assertEquals(listOf(AirportStop.Role.Departure, AirportStop.Role.Connection), AirportStop.of(a, null, plan).map { it.role })
    }

    @Test fun asksOnceADayAtMost() = runBlocking {
        MockWebServer().use { server ->
            var now = T0
            val map = OpenAirportMap(OkHttpClient(), MemoryFileStore(), Clock { now }, server.url("/").toString())
            server.enqueue(MockResponse().setResponseCode(504))
            assertNull(map.places(LHR)); assertNull("not again today", map.places(LHR)); assertEquals(1, server.requestCount)
            now = T0 + Duration.ofHours(25)
            server.enqueue(MockResponse().setBody("""{"elements":[{"type":"node","id":1,"lat":51.4,"lon":-0.4,"tags":{"amenity":"cafe"}}]}"""))
            assertEquals(1, map.places(LHR)?.size)
            now += Duration.ofDays(6)
            assertEquals(1, map.places(LHR)?.size); assertEquals("kept for a week", 2, server.requestCount)
            now += Duration.ofDays(2)
            server.enqueue(MockResponse().setResponseCode(500))
            assertEquals("the old ones while nobody answers", 1, map.places(LHR)?.size); assertEquals(3, server.requestCount)
            assertFalse("nothing but the place is sent", server.takeRequest().body.readUtf8().contains("LHR"))
        }
    }

    @Test fun withoutAConnectionTheDayIsNotUsedUp() = runBlocking {
        val files = MemoryFileStore()
        assertNull(OpenAirportMap(OkHttpClient(), files, Clock { T0 }, "http://127.0.0.1:1/").places(LHR))
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"elements":[{"type":"node","id":1,"lat":51.4,"lon":-0.4,"tags":{"amenity":"cafe"}}]}"""))
            assertEquals(1, OpenAirportMap(OkHttpClient(), files, Clock { T0 }, server.url("/").toString()).places(LHR)?.size)
        }
    }
}
