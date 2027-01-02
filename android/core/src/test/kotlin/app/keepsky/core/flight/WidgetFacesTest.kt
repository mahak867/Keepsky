package app.keepsky.core.flight

import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.Instant

class WidgetFacesTest {
    @Before fun fixedClock() { Fmt.clock24 = true }
    @After fun languageClock() { Fmt.clock24 = null }

    private val f = flight(gate = "B12")
    private val lands = T0 + hours(8) - min(8)
    private fun face(f: Flight = this.f, now: Instant) = WidgetFaces.next(f, now, canLookUp = true)

    @Test fun `far away it says days, close by it ticks, at the end it gives the time`() {
        val week = face(now = T0 - hours(24 * 6 + 3))
        assertEquals("Departs in" to "6 days", week.label to week.value)
        assertNull(week.ticksTo)
        assertEquals("tomorrow, by the calendar there", "1 day", face(now = T0 - hours(25)).value)
        val today = face(now = T0 - hours(3))
        assertEquals("Departs in" to T0, today.label to today.ticksTo)
        val soon = face(now = T0 - min(10))
        assertEquals("Departs" to "11:00", soon.label to soon.value)
        assertNull(soon.ticksTo)
        assertEquals("Lands in" to lands, face(now = T0 + hours(1)).let { it.label to it.ticksTo })
        assertEquals("Lands" to "13:52", face(now = lands - min(4)).let { it.label to it.value })
        assertEquals("Landed" to "13:52", face(now = lands + min(3)).let { it.label to it.value })
        assertEquals("Arrived" to "14:00", face(now = lands + min(30)).let { it.label to it.value })
    }

    @Test fun `a clock never ticks closer to zero than the last minutes`() {
        var t = T0 - hours(30)
        while (t < lands + hours(1)) {
            face(now = t).ticksTo?.let { assertTrue("$t", it - WidgetFaces.LAST_MINUTES > t || it - WidgetFaces.LAST_MINUTES == t) }
            t += Duration.ofSeconds(90)
        }
    }

    @Test fun `it is drawn again at every moment that changes it`() {
        val wide = f.arrival { copy(gate = "7", baggageBelt = "4") }
        var t = T0 - hours(60)
        var draws = 0
        while (true) {
            val next = WidgetFaces.nextChange(listOf(wide), t) ?: break
            assertTrue(next > t)
            // Just before the next change it still says what it said.
            fun still(at: Instant) = face(wide, at).copy(progress = 0.0)
            assertEquals("$t to $next", still(t), still(next - Duration.ofSeconds(1)))
            t = next
            draws++
        }
        assertEquals("until it has been down for six hours", wide.arrival.best + hours(6), t)
        assertTrue("$draws is a lot of work for one flight", draws < 70)
    }

    @Test fun `the gate follows you`() {
        val both = f.arrival { copy(gate = "7") }
        assertEquals("Gate B12", face(both, T0 - hours(1)).gate)
        assertEquals("Gate 7", face(both, T0 + hours(1)).gate)
        assertEquals("Belt 4", face(both.arrival { copy(baggageBelt = "4") }, T0 + hours(1)).gate)
        assertEquals("Terminal 5", face(flight().departure { copy(terminal = "5") }, T0 - hours(1)).gate)
        assertEquals("", face(flight(), T0 - hours(1)).gate)
    }

    @Test fun `status and colour`() {
        assertEquals("On time" to Tone.Ok, face(now = T0 - hours(3)).let { it.status to it.tone })
        assertEquals("25m late" to Tone.Warn, face(flight(delay = 25), T0 - hours(3)).let { it.status to it.tone })
        assertTrue(face(flight(delay = 25), T0 - hours(3)).from.late)
        assertEquals("" to Tone.Muted, face(flight(source = FlightSource.Manual), T0 - hours(3)).let { it.status to it.tone })
        val off = face(f.reported(FlightPhase.Cancelled), T0 - hours(3))
        assertEquals(listOf("Cancelled", "Cancelled", "Contact the airline", ""), listOf(off.status, off.value, off.label, off.gate))
        assertNull(off.ticksTo)
        val away = face(f.reported(FlightPhase.Diverted).copy(divertedTo = BOS), T0 + hours(4))
        assertEquals(listOf("Now going to", "Boston", "BOS", ""), listOf(away.label, away.value, away.to.code, away.to.time))
    }

    @Test fun `TalkBack hears times that stay true`() {
        assertEquals("BA 117 to New York. On time. Departs Mon, Jun 1 11:00. Gate B12", face(now = T0 - hours(3)).spoken.replace("Mon 1 Jun", "Mon, Jun 1"))
        assertTrue(face(f.copy(source = FlightSource.Sample), T0 - hours(3)).let { it.isSample && it.spoken.startsWith("Sample data. ") && !it.canCheck })
        assertFalse(WidgetFaces.next(f, T0, canLookUp = false).canCheck)
    }

    @Test fun `a widget follows the next flight or the one you picked`() {
        val now = T0 - hours(3)
        val later = flight(id = "b", departs = T0 + hours(48))
        val theirs = flight(id = "m", departs = T0 - hours(1)).copy(friendName = "Meera")
        val all = FlightsState(flights = listOf(later, f), friendFlights = listOf(theirs))
        assertEquals("f1", WidgetFaces.flight(all, WidgetPick.Next, now)?.id)
        assertEquals("b", WidgetFaces.flight(all, WidgetPick.One("b"), now)?.id)
        assertEquals("m", WidgetFaces.flight(all, WidgetPick.One("m"), now)?.id)
        assertEquals("Meera", WidgetFaces.next(theirs, now, canLookUp = true).friend)
        assertTrue(WidgetFaces.next(theirs, now, canLookUp = true).spoken.startsWith("Shared by Meera. "))
        assertNull(face(now = now).friend)
        assertNull(WidgetFaces.flight(all, WidgetPick.One("gone"), now))
        assertEquals(EmptyFace.Opens.Picker, WidgetFaces.empty(WidgetPick.One("gone")).opens)
        assertEquals("No upcoming flights", WidgetFaces.empty(WidgetPick.Next).title)
        val landed = flight(id = "c", departs = T0 - hours(30))
        val old = flight(id = "d", departs = T0 - hours(90))
        assertEquals(listOf("f1", "b", "c"), FlightPick.pickable(listOf(later, landed, old, f), now).map { it.id })
        assertEquals(listOf("f1", "b", "c"), FlightPick.pickable(listOf(later, landed, old, f), T0 + hours(1)).map { it.id })
    }

    @Test fun `a flight on its way to another airport stays the one that matters`() {
        val away = f.reported(FlightPhase.Diverted).copy(divertedTo = BOS)
        val later = flight(id = "b", departs = T0 + hours(30))
        assertEquals("f1", FlightPick.featured(listOf(later, away), T0 + hours(4))?.id)
        assertEquals("b", FlightPick.featured(listOf(later, away), T0 + hours(12))?.id)
    }

    // Today's trip

    private val delhi = flight(id = "1", number = "BA 142", from = LHR, to = DEL)
    private val on = flight(id = "2", number = "AI 1", from = DEL, to = BOS, departs = T0 + hours(10), gate = "9")
    private val home = flight(id = "3", number = "BA 212", from = BOS, to = LHR, departs = T0 + hours(24 * 14))

    @Test fun `a trip is the legs joined by a stop, not next week's flight home`() {
        val trip = WidgetFaces.trip(listOf(home, on, delhi), T0 - hours(2))!!
        assertEquals("Today's trip", trip.title)
        assertEquals("2 flights", trip.count)
        assertEquals("LHR → DEL → BOS", trip.route)
        assertEquals(0, trip.current)
        assertEquals("2h 00m to change planes in Delhi", trip.legs[0].connection?.text)
        assertNull(trip.legs[1].connection)
        assertEquals("Gate 9", trip.legs[1].status)
        assertEquals(1, WidgetFaces.trip(listOf(home, on, delhi), T0 + hours(9))!!.current)
        assertTrue(WidgetFaces.trip(listOf(on, delhi), T0 - hours(40))!!.title.startsWith("Next trip · "))
        assertNull(WidgetFaces.trip(emptyList(), T0))
    }

    @Test fun `flights at the same time are not one trip, a missed connection is`() {
        val elsewhere = flight(id = "x", from = BOS, to = JFK, departs = T0 + hours(1))
        assertEquals(1, WidgetFaces.trip(listOf(delhi, elsewhere), T0 - hours(2))!!.legs.size)
        val late = delhi.arrival { copy(revised = scheduled + hours(3)) }
        val trip = WidgetFaces.trip(listOf(late, on), T0 - hours(2))!!
        assertEquals(2, trip.legs.size)
        assertTrue(trip.legs[0].connection!!.tight)
        assertEquals("a sample never joins your own", 1, WidgetFaces.trip(listOf(delhi, on.copy(source = FlightSource.Sample)), T0 - hours(2))!!.legs.size)
        val off = on.reported(FlightPhase.Cancelled)
        assertNull("no time to change to a flight that is off", WidgetFaces.trip(listOf(delhi, off), T0 - hours(2))!!.legs[0].connection)
    }

    @Test fun `the rows that fit keep the current leg`() {
        val legs = (0..6).map { flight(id = "$it", departs = T0 + hours(12 * it), block = hours(10), from = LHR, to = LHR) }
        fun trip(now: Instant) = WidgetFaces.trip(legs, now)!!
        assertEquals(listOf("0", "1", "2"), trip(T0 - hours(1)).rows(3).map { it.flightId })
        assertEquals(listOf("2", "3", "4"), trip(T0 + hours(37)).rows(3).map { it.flightId })
        assertEquals(listOf("3"), trip(T0 + hours(37)).rows(1).map { it.flightId })
        assertEquals(listOf("4", "5", "6"), trip(T0 + hours(73)).rows(3).map { it.flightId })
        assertEquals("4 more legs in Keepsky", trip(T0).hidden(3))
        assertNull(trip(T0).hidden(7))
        assertEquals("LHR → LHR → … → LHR", trip(T0).route)
    }

    @Test fun `larger letters or a smaller widget mean fewer lines`() {
        assertEquals(setOf(WidgetFit.Part.Figure, WidgetFit.Part.Route, WidgetFit.Part.Status), WidgetFit.small(110f, 1f))
        assertEquals(7, WidgetFit.small(180f, 1f).size)
        assertTrue(WidgetFit.small(180f, 2f).size < 7)
        assertTrue(WidgetFit.wide(110f, 1f).containsAll(listOf(WidgetFit.Part.Heading)))
        assertEquals(6, WidgetFit.wide(180f, 1f).size)
    }

    @Test fun `the trip widget fills up with legs and says how many are left out`() {
        assertEquals(WidgetFit.Trip(1, route = true, title = false, more = false), WidgetFit.trip(110f, 1f, 2))
        assertEquals(WidgetFit.Trip(1, route = true, title = true, more = true), WidgetFit.trip(150f, 1f, 2))
        assertEquals(WidgetFit.Trip(2, route = true, title = true, more = false), WidgetFit.trip(190f, 1f, 2))
        assertEquals("the third one makes room for the words", WidgetFit.Trip(2, route = true, title = true, more = true), WidgetFit.trip(240f, 1f, 5))
        assertEquals(WidgetFit.Trip(1, route = false, title = false, more = false), WidgetFit.trip(110f, 1.6f, 2))
        for (count in 1..6) for (h in 110..500 step 7) for (scale in listOf(1f, 1.3f, 2f)) {
            val t = WidgetFit.trip(h.toFloat(), scale, count)
            val used = 26 + t.legs * (34 * scale + 8) + (t.legs - 1) * (4 + 17 * scale) + (if (t.route) 28 else 0) + (if (t.title) 17 * scale else 0f) + (if (t.more) 4 + 17 * scale else 0f)
            assertTrue("$t in $h at $scale", used <= h + 0.1f || t.legs == 1 && !t.route)
            assertTrue(t.legs in 1..count && !(t.more && t.legs == count))
        }
    }

    @Test fun `only what shows makes it draw again`() {
        val moved = f.copy(notes = "aisle", events = emptyList(), lastUpdated = T0 + min(3))
        assertEquals(WidgetFaces.digest(listOf(f.copy(lastUpdated = T0))), WidgetFaces.digest(listOf(moved)))
        assertNotEquals(WidgetFaces.digest(listOf(f)), WidgetFaces.digest(listOf(flight(gate = "C3"))))
    }

    @Test fun `the days count down to the day itself, where you leave from`() {
        val trip = flight(from = JFK, to = LHR, departs = at("2026-06-12T02:00:00Z"))
        val days = WidgetFaces.days(listOf(trip), at("2026-06-01T12:00:00Z"))!!
        // 10 PM on the 11th in New York.
        assertEquals(10, days.days)
        assertEquals("days to go", days.label)
        assertEquals("JFK → LHR", days.route)
        val eve = WidgetFaces.days(listOf(trip), at("2026-06-11T03:00:00Z"))!!
        assertEquals(1, eve.days)
        assertEquals("day to go", eve.label)
        assertNull("The day itself belongs to the flight", WidgetFaces.days(listOf(trip), at("2026-06-11T12:00:00Z")))
        assertNull(WidgetFaces.days(emptyList(), T0))
        assertNull("In the air now", WidgetFaces.days(listOf(flight(id = "up"), trip), T0 + hours(2)))
        assertNull(WidgetFaces.days(listOf(trip.reported(FlightPhase.Cancelled)), at("2026-06-01T12:00:00Z")))
    }
}
