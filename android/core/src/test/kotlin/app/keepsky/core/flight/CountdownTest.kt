package app.keepsky.core.flight

import app.keepsky.core.model.Airport
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightEvent
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import app.keepsky.core.model.LivePosition
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.Instant

// BA 117 leaves London at 11:00 (10:00 UTC), boards from 10:25, shuts at 10:50, takes off at 11:16, lands at 18:52 UTC
// less 8 hours of block: 14:00 minus 8 minutes in New York.
class CountdownTest {
    @Before fun fixedClock() { Fmt.clock24 = true }
    @After fun languageClock() { Fmt.clock24 = null }

    private val f = flight(gate = "B12").departure { copy(terminal = "5") }.copy(seat = "14A", bookingCode = "ABC123", lastUpdated = T0 - min(200))
    private val lands = T0 + hours(8) - min(8)
    private fun card(f: Flight = this.f, now: Instant) = Countdown.card(f, now, LHR.zone)
    private fun cancelled(at: Instant) = f.reported(FlightPhase.Cancelled).copy(events = listOf(FlightEvent(at, EventKind.Cancelled, "Cancelled")))

    @Test fun `it runs from 4 hours before you leave until 15 minutes after landing`() {
        val w = Countdown.window(f)!!
        assertEquals(T0 - hours(4), w.start)
        assertEquals(lands + min(15), w.end)
        assertFalse(Countdown.isDue(f, w.start - min(1)))
        assertTrue(Countdown.isDue(f, w.start))
        assertTrue(Countdown.isDue(f, w.end - min(1)))
        assertFalse(Countdown.isDue(f, w.end))
        assertEquals("a delay keeps the card up", T0 - hours(4), Countdown.window(flight(delay = 300))!!.start)
        assertTrue("a long flight has its boarding too", Countdown.isDue(flight(block = hours(14)), T0 - min(30)))
    }

    @Test fun `a cancelled flight stays for 15 minutes, and only when the card was up`() {
        assertEquals(T0 - min(45), Countdown.window(cancelled(T0 - min(60)))!!.end)
        assertNull(Countdown.window(cancelled(T0 - hours(9))))
        assertNull("nobody knows when", Countdown.window(f.reported(FlightPhase.Cancelled)))
    }

    @Test fun `a diverted flight stays until it is down`() {
        val away = f.reported(FlightPhase.Diverted)
        assertEquals(lands + hours(1), Countdown.window(away)!!.end)
        val down = LivePosition(42.0, -71.0, onGround = true, reportedAt = T0 + hours(6), source = "test")
        assertEquals(T0 + hours(6) + min(15), Countdown.window(away.copy(position = down))!!.end)
    }

    @Test fun `before boarding it counts down to boarding`() {
        val c = card(now = T0 - hours(2))
        assertEquals(CountdownCard.Stage.BeforeBoarding, c.stage)
        assertEquals("Boards in", c.label)
        assertEquals(T0 - min(35), c.ticksTo)
        assertEquals("Boards about 10:25 · Gate B12", c.title)
        assertEquals("On time · BA 117 · LHR → JFK · Terminal 5 · Seat 14A", c.text)
        assertEquals(listOf("Gate B12", "Terminal 5", "Seat 14A"), c.facts.map { it.text })
        assertEquals(Tone.Ok, c.tone)
        assertEquals(0.0, c.progress, 0.0)
        assertEquals("the next words come with boarding", T0 - min(35), c.turnsAt)
        assertNull("nothing moves yet", c.movesAt)
        assertEquals("Last checked 07:40", c.checked)
        assertNull(card(f.copy(gate()), now = T0 - hours(2)).facts.firstOrNull { it.kind == CountdownCard.FactKind.Gate })
        assertEquals("Boards about 10:25", card(f.copy(gate()), now = T0 - hours(2)).title)
    }

    private fun Flight.copy(departure: app.keepsky.core.model.Endpoint) = copy(departure = departure)
    private fun gate() = f.departure.copy(gate = " ")

    @Test fun `boarding counts to the doors, then to departure`() {
        val boarding = card(now = T0 - min(30))
        assertEquals("Doors close in", boarding.label)
        assertEquals(T0 - min(10), boarding.ticksTo)
        assertEquals("Boarding · Gate B12", boarding.title)
        assertEquals("Doors close 10:50 · BA 117 · LHR → JFK · Terminal 5 · Seat 14A", boarding.text)
        val closed = card(now = T0 - min(5))
        assertEquals(CountdownCard.Stage.Boarding, closed.stage)
        assertEquals("Departs in", closed.label)
        assertEquals(T0, closed.ticksTo)
        assertEquals("Doors closing · Gate B12", closed.title)
        assertEquals(T0, closed.turnsAt)
    }

    @Test fun `in the air it counts down to landing and the plane moves on`() {
        val there = f.arrival { copy(gate = "7", terminal = "8") }
        val c = card(there, T0 + hours(4))
        assertEquals(CountdownCard.Stage.InTheAir, c.stage)
        assertEquals("Lands in", c.label)
        assertEquals(lands, c.ticksTo)
        assertEquals("Lands at 13:52", c.title)
        assertEquals("BA 117 · LHR → JFK · Gate 7 · Terminal 8", c.text)
        assertTrue(c.progress in 0.4..0.6)
        assertTrue(c.movesAt!! >= T0 + hours(4) + min(5))
        assertTrue(c.facts.none { it.kind == CountdownCard.FactKind.Seat })
        assertEquals("before takeoff too", "Lands in", card(now = T0 + min(5)).label)
        assertEquals("Taxiing", card(now = T0 + min(5)).status)
    }

    @Test fun `it never counts below zero`() {
        // The source says it is still flying, eight minutes past the time it should have landed.
        val late = f.reported(FlightPhase.EnRoute).copy(lastUpdated = lands + min(5))
        val c = card(late, lands + min(8))
        assertEquals("Lands in", c.label)
        assertNull(c.ticksTo)
        assertEquals("now", c.value)
        assertTrue("and stays while that is so", Countdown.isDue(late, lands + min(17)))
        assertFalse("but not on old news", Countdown.isDue(late, lands + min(30)))
        var t = T0 - hours(5)
        while (t < lands + min(20)) {
            card(now = t).let { assertTrue("$t", it.ticksTo == null || it.ticksTo!! > t); assertTrue("$t", it.turnsAt > t) }
            t += Duration.ofSeconds(150)
        }
    }

    @Test fun `landed says where you are and where the bags come out`() {
        val c = card(f.arrival { copy(gate = "7", baggageBelt = "4") }, lands + min(2))
        assertEquals(CountdownCard.Stage.Landed, c.stage)
        assertEquals("Welcome to New York", c.title)
        assertEquals("Belt 4", c.value)
        assertEquals("Belt 4", c.short)
        assertEquals("Belt 4 · Gate 7 · BA 117 · LHR → JFK", c.text)
        assertNull(c.ticksTo)
        assertEquals("Landed", card(now = lands + min(2)).value)
        assertEquals("Arrived", card(now = lands + min(9)).value)
        assertEquals(1.0, card(now = lands + min(9)).progress, 0.0)
    }

    @Test fun `a delay moves the clock, says so and keeps the old time`() {
        val c = card(flight(delay = 25), T0 - hours(1))
        assertEquals("25m late", c.status)
        assertEquals(Tone.Warn, c.tone)
        assertEquals(T0 - min(10), c.ticksTo)
        assertEquals("11:25", c.from.time)
        assertEquals("11:00", c.from.was)
        assertNull("four minutes isn't worth a line", card(flight(delay = 4), T0 - hours(1)).from.was)
    }

    @Test fun `cancelled and diverted say what happened`() {
        val off = card(cancelled(T0 - min(60)), T0 - min(50))
        assertEquals("BA 117 is cancelled", off.title)
        assertEquals("Cancelled", off.value)
        assertEquals(Tone.Bad, off.tone)
        assertEquals("Cancelled", off.short)
        assertEquals(0.0, card(cancelled(T0 - min(60)), T0 + hours(1)).progress, 0.0)
        val away = card(f.reported(FlightPhase.Diverted).copy(divertedTo = BOS), T0 + hours(5))
        assertEquals("BA 117 · Diverted to BOS", away.title)
        assertEquals("BOS", away.to.code)
        assertNull(away.ticksTo)
        assertEquals("LHR → JFK won't land as planned. Times and gates will change.", away.text)
    }

    @Test fun `the booking code is never on it, and a typed flight claims nothing`() {
        var t = T0 - hours(4)
        while (t < lands) { assertFalse("ABC123" in card(now = t).toString()); t += min(20) }
        val typed = card(flight(source = FlightSource.Manual), T0 - hours(2))
        assertEquals("", typed.status)
        assertNull(typed.checked)
        assertEquals("BA 117 · LHR → JFK", typed.text)
    }

    @Test fun `one card at a time, for the flight you are on`() {
        val first = flight(id = "a", block = hours(2))
        val second = flight(id = "b", number = "BA 9", from = JFK, to = BOS, departs = T0 + hours(4), block = hours(1))
        fun pick(now: Instant, vararg all: Flight, s: Settings = Settings()) = Countdown.pick(all.toList(), s, now)?.id
        assertEquals("a", pick(T0 + hours(1), second, first))
        assertEquals("the next one as soon as you are down", "b", pick(T0 + hours(2), second, first))
        assertEquals("swiped away, it stays away", "b", pick(T0 + hours(1), second, first.copy(countdown = false)))
        assertNull(pick(T0 + hours(1), first, s = Settings(countdown = false)))
        assertEquals("Sample data", card(first.copy(source = FlightSource.Sample), T0 + hours(1)).let { it.checked.takeIf { _ -> !it.canCheck } })
        assertEquals("asked for on the flight itself", "a", pick(T0 + hours(1), first.copy(countdown = true), s = Settings(countdown = false)))
        val sample = first.copy(source = FlightSource.Sample)
        assertNull("a made-up trip never comes by itself", pick(T0 + hours(1), sample))
        assertEquals("a", pick(T0 + hours(1), sample.copy(countdown = true)))
        assertEquals("a cancelled flight gives way", "b", pick(T0 + min(5), second, first.copy(phase = FlightPhase.Cancelled, events = listOf(FlightEvent(T0, EventKind.Cancelled, "")))))
        assertEquals(T0, Countdown.nextStart(listOf(first, second), Settings(), T0 - min(10)))
        assertNull(Countdown.nextStart(listOf(first), Settings(), T0))
        assertNull(Countdown.nextStart(listOf(first), Settings(countdown = false), T0 - hours(20)))
    }

    @Test fun `a switch keeps only what differs from the setting`() {
        val on = Settings()
        val off = Settings(countdown = false)
        val sample = f.copy(source = FlightSource.Sample)
        assertEquals(listOf(null, false, true, null), listOf(Countdown.choice(f, on, true), Countdown.choice(f, on, false), Countdown.choice(f, off, true), Countdown.choice(f, off, false)))
        assertEquals("a sample has to be asked for", listOf(true, null), listOf(Countdown.choice(sample, on, true), Countdown.choice(sample.copy(countdown = true), on, false)))
    }

    @Test fun `your choice survives new data`() {
        val kept = FlightReconciler.merge(f.copy(countdown = false), f.copy(countdown = null, departure = f.departure.copy(gate = "C3")), T0 - hours(3))
        assertEquals(false, kept.countdown)
        assertEquals("C3", kept.departure.gate)
        assertNotNull(Countdown.window(kept))
    }
}
