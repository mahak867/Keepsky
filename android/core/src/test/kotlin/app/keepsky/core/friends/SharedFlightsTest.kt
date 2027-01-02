package app.keepsky.core.friends

import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.data.FlightDataException
import app.keepsky.core.data.FlightDataSource
import app.keepsky.core.feed.FeedRules
import app.keepsky.core.flight.AlertPolicy
import app.keepsky.core.flight.BOS
import app.keepsky.core.flight.DEL
import app.keepsky.core.flight.FlightProblem
import app.keepsky.core.flight.FlightStore
import app.keepsky.core.flight.JFK
import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.Logbook
import app.keepsky.core.flight.Settings
import app.keepsky.core.flight.T0
import app.keepsky.core.flight.Urgency
import app.keepsky.core.flight.arrival
import app.keepsky.core.flight.departure
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import app.keepsky.core.flight.min
import app.keepsky.core.keepsake.Print
import app.keepsky.core.model.Airport
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightEvent
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.passport.Achievements
import app.keepsky.core.store.Clock
import app.keepsky.core.store.MemoryFileStore
import app.keepsky.core.store.MemorySecretStore
import app.keepsky.core.travel.FlightCsv
import app.keepsky.core.travel.PassengerRights
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SharedFlightsTest {
    private val db = AirportDatabase.shared.value
    private fun read(link: String) = FollowLink.read(link, db::airport)
    private val theirs = flight().copy(friendName = "Asha")

    // The link

    @Test fun `a link carries the flight and a name, and nothing personal`() {
        val f = flight(number = "XX 12", gate = "B2").copy(seat = "42K", bookingCode = "QX7PZB", notes = "x")
        val link = FollowLink.make(f, " Sam & Mei ")
        assertEquals("keepsky://flight?n=XX%2012&from=LHR&to=JFK&dep=${T0.epochSecond}&arr=${(T0 + hours(8)).epochSecond}&by=Sam%20%26%20Mei", link)
        val back = read(link)!!
        assertEquals("XX 12", back.number); assertEquals("LHR", back.departure.airport.code); assertEquals("JFK", back.arrival.airport.code)
        assertEquals(T0, back.departure.scheduled); assertEquals("Sam & Mei", back.friendName)
        assertNull(back.departure.gate)
        assertEquals("A friend", read(FollowLink.make(f, ""))!!.friendName)
    }

    @Test fun `reads what an iPhone sends, the app's old name too, and finds it in a message`() {
        val query = "flight?n=BA%20117&from=LHR&to=JFK&dep=1900000000&arr=1900028800&by=Zo%C3%AB+Q"
        assertEquals("Zoë+Q", read("keepsky://$query")!!.friendName)
        assertNotNull(read("contrail://$query"))
        assertEquals("keepsky://$query", FollowLink.find("BA 117 LHR → JFK\n\nTrack it in Keepsky: keepsky://$query\nSee you!"))
        assertNull(FollowLink.find("https://example.com/flight?n=1"))
    }

    @Test fun `anyone can write a link, so what doesn't hold is refused`() {
        fun link(n: String = "BA117", from: String = "LHR", to: String = "JFK", dep: String = "1900000000", arr: String = "1900028800") = "keepsky://flight?n=$n&from=$from&to=$to&dep=$dep&arr=$arr&by=x"
        assertNotNull(read(link()))
        for (bad in listOf(
            link(n = "hello"), link(n = "BA1234567890123"), link(from = "ZZZZ"), link(to = "LONDON"), link(dep = "NaN"), link(arr = "Infinity"), link(arr = "1900000000"), link(arr = "1900090000"),
            link(dep = "99999999999999"), "keepsky://open?id=1", "https://flight?n=BA117", "keepsky://flight", "keepsky://flight?n=%zz", "", link().replace("&from=LHR", ""),
        )) assertNull(bad, read(bad))
        // The name is someone else's text.
        assertEquals("A B", read(link() .replace("by=x", "by=A%0A%E2%80%AE%20B"))!!.friendName)
        assertEquals(40, read(link().replace("by=x", "by=" + "a".repeat(200)))!!.friendName!!.length)
    }

    // In your list, and never counted as yours

    @Test fun `flights saved before friends were there still load`() {
        val old = KeepskyJson.encodeToString(Flight.serializer(), flight()).replace(Regex(",?\"friendName\":[^,}]*"), "")
        val f = KeepskyJson.decodeFromString(Flight.serializer(), old)
        assertNull(f.friendName); assertFalse(f.isFriend)
        assertEquals(emptyList<FriendProfile>(), KeepskyJson.decodeFromString(Settings.serializer(), """{"useMiles":true}""").friends)
        assertEquals(theirs, KeepskyJson.decodeFromString(Flight.serializer(), KeepskyJson.encodeToString(Flight.serializer(), theirs)))
    }

    private fun store() = FlightStore(CoroutineScope(Dispatchers.Unconfined), MemoryFileStore(), MemorySecretStore(), Clock { T0 - hours(2) }, { true }, AirportDatabase.shared, { null }, { error("no server") }, io = Dispatchers.Unconfined)
        .also { s -> runBlocking { s.state.first { it.loaded } } }

    @Test fun `followed apart from yours, even when it is the same flight`() {
        val s = store()
        s.add(flight(id = "mine")); s.add(theirs.copy(id = "a")); s.add(theirs.copy(id = "b"))
        val state = s.state.value
        assertEquals(listOf("mine"), state.flights.map { it.id }); assertEquals(listOf("a"), state.friendFlights.map { it.id })
        assertEquals("Asha", state.find("a")!!.friendName)
        assertEquals("Shared by Asha", state.friendFlights.single().events.single().message)
        assertEquals(listOf(FriendProfile("Asha", FriendAlerts.Basics)), state.settings.friends)
        s.removeFriend("Asha")
        assertTrue(s.state.value.friendFlights.isEmpty() && s.state.value.settings.friends.isEmpty())
        assertEquals(1, s.state.value.flights.size)
    }

    @Test fun `it counts nowhere`() {
        val done = theirs.copy(phase = FlightPhase.Arrived).arrival { copy(actual = T0 + hours(12)) }
        val after = T0 + hours(48)
        val both = listOf(done)
        assertEquals(0, Logbook.of(both, after).count)
        assertTrue(Achievements.counted(both, after).isEmpty())
        assertEquals(0, FriendRules.card(both, after).all.flights)
        assertFalse(Print.isReady(done, after))
        assertEquals(1, Print.sealNumber(flight(id = "x", departs = T0 + hours(20)), both))
        assertTrue(PassengerRights.assess(done).isEmpty())
        assertTrue(FeedRules.routes(both).isEmpty() && FeedRules.postable(both, after).isEmpty())
        assertEquals(1, FlightCsv.export(both).trim().lines().size)
    }

    // Alerts

    private fun alert(f: Flight, kind: EventKind, level: FriendAlerts, on: Boolean = true, before: Flight = theirs) =
        AlertPolicy.alert(listOf(FlightEvent(T0, kind, "x")), f, before, Settings(alertFriends = on).withFriendAlerts("Asha", level), true, mutableMapOf(), T0 - hours(1))

    @Test fun `each person has a level of their own`() {
        val landed = theirs.copy(phase = FlightPhase.Landed)
        val gate = theirs.departure { copy(gate = "B2") }
        val late = theirs.departure { copy(revised = T0 + min(20)) }.arrival { copy(revised = T0 + hours(8) + min(20)) }
        val later = theirs.departure { copy(revised = T0 + min(35)) }
        assertNull(alert(landed, EventKind.Landed, FriendAlerts.None))
        assertNull(alert(theirs.copy(phase = FlightPhase.Cancelled), EventKind.Cancelled, FriendAlerts.JustLanded))
        assertNotNull(alert(landed, EventKind.Landed, FriendAlerts.JustLanded))
        assertNull(alert(gate, EventKind.GateChange, FriendAlerts.Basics))
        assertNotNull(alert(gate, EventKind.GateChange, FriendAlerts.Everything))
        assertNull(alert(late, EventKind.Delay, FriendAlerts.Basics))
        assertNotNull(alert(later, EventKind.Delay, FriendAlerts.Basics))
        assertNull(alert(landed, EventKind.Landed, FriendAlerts.Everything, on = false))
    }

    @Test fun `an alert says whose flight it is, and is never urgent`() {
        val a = alert(theirs.copy(phase = FlightPhase.Cancelled), EventKind.Cancelled, FriendAlerts.Basics)!!
        assertTrue(a.title, a.title.startsWith("Asha: "))
        assertEquals(Urgency.Normal, a.urgency)
        assertTrue(AlertPolicy.reminders(theirs, Settings(), T0 - hours(23)).isEmpty())
    }

    // What the flights shared with you say

    private fun trip(number: String, from: Airport, to: Airport, departs: Int, who: String? = "Asha") = flight(number, from, to, T0 + hours(departs), hours(3), id = number).copy(friendName = who)

    @Test fun `totals count what has landed`() {
        val t = FriendInsights.totals(listOf(trip("AA 1", LHR, JFK, 0), trip("AA 2", JFK, LHR, 30), trip("AA 3", LHR, DEL, 1).copy(phase = FlightPhase.Cancelled)), T0 + hours(10))
        assertEquals(1, t.flights)
        assertEquals(setOf("United Kingdom", "United States"), t.countries)
        assertEquals(5_540.0, t.km, 60.0)
    }

    @Test fun `airports you all pass through, and who does most`() {
        val r = FriendInsights.regulars(listOf(trip("BA 1", LHR, DEL, 0, who = null)), listOf(trip("AA 1", LHR, JFK, 0), trip("AA 2", JFK, LHR, 30)))
        assertEquals(listOf("LHR" to 3, "JFK" to 2, "DEL" to 1), r.map { it.airport.code to it.visits })
        assertEquals("Asha" to 2, r[0].topVisitor to r[0].topVisitorCount)
        assertNull("that is you", r[2].topVisitor)
    }

    @Test fun `a connection is the next flight from where the last one landed, within a day`() {
        val c = FriendInsights.connections(listOf(trip("AA 1", LHR, JFK, 0), trip("AA 2", JFK, BOS, 6), trip("AA 3", BOS, JFK, 60)))
        assertEquals("AA 1" to "AA 2", c.single().let { it.first.number to it.next.number })
    }

    // Other flights

    @Test fun `other flights are asked for once lookups are on, and an empty board is an answer`() = runBlocking {
        val source = object : FlightDataSource {
            override val name = "Test"; override val isSample = false
            override suspend fun flights(number: String, day: LocalDate) = throw FlightDataException(FlightProblem(FlightProblem.Kind.NotFound, "x"))
            override suspend fun refresh(flight: Flight) = flight
            override suspend fun inbound(flight: Flight) = null
        }
        val f = flight(source = FlightSource.Manual).copy(phase = FlightPhase.Cancelled)
        val bare = store().also { it.add(f) }
        assertEquals(FlightProblem.Kind.Off, (bare.alternates("f1") as app.keepsky.core.flight.AlternateFlights.Answer.Failed).problem.kind)
        val s = FlightStore(CoroutineScope(Dispatchers.Unconfined), MemoryFileStore(), MemorySecretStore(), Clock { T0 }, { true }, AirportDatabase.shared, { "https://x.example" }, { source }, io = Dispatchers.Unconfined)
        s.state.first { it.source.canLookUp }; s.add(f)
        assertTrue((s.alternates("f1") as app.keepsky.core.flight.AlternateFlights.Answer.Found).options.isEmpty())
    }
}
