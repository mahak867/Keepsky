package app.keepsky.core.keepsake

import app.keepsky.core.flight.T0
import app.keepsky.core.flight.arrival
import app.keepsky.core.flight.departure
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import app.keepsky.core.flight.min
import app.keepsky.core.flight.reported
import app.keepsky.core.flight.BOS
import app.keepsky.core.flight.Fmt
import app.keepsky.core.keepsake.WindowLight.Sky
import app.keepsky.core.keepsake.WindowLight.Words
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WindowTest {
    // The light

    @Test fun `each picture is the whole view at its own sun height`() {
        assertEquals(Sky.Night, WindowLight.of(-40.0, true).over)
        assertEquals(Sky.Day, WindowLight.of(50.0, true).under)
        for ((sun, sky) in listOf(-14.0 to Sky.Night, -5.0 to Sky.Dusk, 2.0 to Sky.Sun)) WindowLight.of(sun, true).let {
            assertEquals(sky, it.under)
            assertEquals(0.0, it.mix, 1e-9)
        }
    }

    @Test fun `in between, one sky fades into the next`() {
        val l = WindowLight.of(9.0, true)
        assertEquals(Sky.Sun to Sky.Day, l.under to l.over)
        assertEquals(0.5, l.mix, 1e-9)
    }

    @Test fun `low sun glows on the surround`() {
        assertEquals(1.0, WindowLight.of(3.0, true).glow, 1e-9)
        assertEquals(0.0, WindowLight.of(12.5, true).glow, 1e-9)
        assertEquals(0.0, WindowLight.of(-30.0, true).glow, 1e-9)
    }

    @Test fun `words for the light`() {
        fun words(sun: Double, up: Boolean) = WindowLight.of(sun, up).words
        assertEquals(listOf(Words.Daylight, Words.Sunrise, Words.Sunset, Words.FirstLight, Words.Twilight, Words.Night),
            listOf(words(7.0, true), words(3.0, true), words(3.0, false), words(-4.0, true), words(-4.0, false), words(-9.0, true)))
    }

    @Test fun `the light is the flight's own, not the reader's`() {
        // London to New York, 11:00 local on a June morning: day at takeoff, day along the way.
        val f = flight()
        assertEquals(Words.Daylight, WindowLight.of(f, T0 - hours(48)).words)
        // The same number at 23:00 leaves in the dark, whenever it is looked at.
        val late = flight(departs = T0 + hours(12))
        assertEquals(Words.Night, WindowLight.of(late, T0 - hours(48)).words)
        // Landed: the light at landing. 18:00 UTC is 14:00 in New York.
        assertEquals(Words.Daylight, WindowLight.of(f, T0 + hours(30)).words)
    }

    // The opening

    @Test fun `the opening starts and ends at rest and never goes back`() {
        assertEquals(0.0, WindowOpening.mark(0.0), 0.0)
        assertEquals(1.0, WindowOpening.mark(WindowOpening.MARK), 0.0)
        assertEquals(WindowOpening.VEIL, WindowOpening.veil(WindowOpening.MARK), 1e-9)
        assertEquals(0.0, WindowOpening.grown(0.0), 0.0)
        for (part in listOf(WindowOpening::mark, WindowOpening::veil, WindowOpening::grown, WindowOpening::lifted, WindowOpening::details)) {
            val steps = (0..100).map { part(it / 100.0 * WindowOpening.PAGE) }
            assertTrue(steps.zipWithNext().all { (a, b) -> b >= a - 1e-6 })
        }
        assertEquals(1.0, WindowOpening.grown(WindowOpening.PAGE), 0.0)
        assertEquals(1.0, WindowOpening.lifted(WindowOpening.PAGE), 0.0)
        assertEquals(1.0, WindowOpening.details(WindowOpening.PAGE), 1e-9)
    }

    @Test fun `the page starts as pale as the list ended, and the blind waits for the window`() {
        assertEquals(1 - WindowOpening.veil(WindowOpening.MARK), WindowOpening.details(0.0), 1e-9)
        val placed = (0..1000).first { WindowOpening.grown(it / 1000.0) == 1.0 } / 1000.0
        assertEquals(0.0, WindowOpening.lifted(placed), 0.0)
        assertTrue("about a second", WindowOpening.MARK + WindowOpening.PAGE <= 1.21)
    }

    @Test fun `curves are the ones CSS draws`() {
        val ease = Curve(0.25, 0.1, 0.25, 1.0)
        assertEquals(0.8024, ease.at(0.5), 0.001)
        assertEquals(0.5, Curve(0.0, 0.0, 1.0, 1.0).at(0.5), 0.001)
        assertEquals(1.0, ease.at(3.0), 0.0)
    }
}

class PassFactsTest {
    @Before fun clock() { Fmt.clock24 = true }
    @After fun back() { Fmt.clock24 = null }

    private val f = flight(gate = "B22").departure { copy(terminal = "5") }.arrival { copy(terminal = "8", gate = "4", baggageBelt = "6") }.copy(seat = "31K", bookingCode = "QX7RT2", notes = "Mum's birthday")

    @Test fun `it follows the flight`() {
        fun stub(at: Int) = PassFacts.of(f, T0 + min(at)).stub.name
        assertEquals(listOf("Boards about", "Doors close", "Takes off", "Takes off", "Lands", "At the gate", "Arrived"), listOf(-300, -30, -5, 5, 60, 475, 600).map(::stub))
    }

    @Test fun `gate and terminal are the ones you need next`() {
        assertEquals(listOf("5", "B22"), PassFacts.of(f, T0 - hours(3)).cells.drop(1).map { it.value })
        assertEquals(listOf("8", "4", "6"), PassFacts.of(f, T0 + hours(2)).cells.drop(1).map { it.value })
        assertEquals(listOf("To come", "To come"), PassFacts.of(flight(), T0 - hours(3)).cells.drop(1).map { it.value })
    }

    @Test fun `it never holds the seat, the booking code or the notes`() {
        for (at in listOf(-300, 60, 600)) PassFacts.of(f, T0 + min(at)).let { facts ->
            for (private in listOf("31K", "QX7RT2", "birthday")) assertFalse(private in facts.toString() || private in facts.spoken)
            assertTrue(facts.spoken.endsWith("A keepsake from Keepsky. Not valid for travel."))
        }
    }

    @Test fun `stamped once it has arrived`() {
        assertNull(PassFacts.of(f, T0 + hours(2)).stamp)
        assertEquals("JFK", PassFacts.of(f, T0 + hours(9)).stamp!!.code)
        assertEquals(1.0, PassFacts.of(f, T0 + hours(9)).along!!, 0.0)
    }

    @Test fun `a cancelled or diverted flight is not flying`() {
        val off = PassFacts.of(f.reported(FlightPhase.Cancelled), T0)
        assertTrue(off.stopped)
        assertNull(off.along)
        assertEquals("Cancelled", off.stub.value)
        val elsewhere = PassFacts.of(f.reported(FlightPhase.Diverted).copy(divertedTo = BOS), T0 + hours(9))
        assertEquals("BOS", elsewhere.to.code)
        assertNull(elsewhere.stamp)
    }

    @Test fun `the timetable's time shows from five minutes off`() {
        assertNull(PassFacts.of(flight(delay = 4), T0).from.was)
        assertEquals("11:00", PassFacts.of(flight(delay = 5), T0).from.was)
        assertTrue(PassFacts.of(flight(source = FlightSource.Sample), T0).sample)
        assertNotNull(PassFacts.of(f, T0).light)
    }
}
