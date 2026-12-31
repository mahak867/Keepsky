package app.keepsky.core.flight

import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cases of the iPhone's AlternateFlightsTests. */
class AlternateFlightsTest {
    private val now = T0 - hours(1)
    private val mine = flight("CB 515")
    private fun row(number: String, minutes: Int, to: app.keepsky.core.model.Airport = JFK, status: String = "Expected", late: Int? = null) =
        BoardRow(number, "Test", to, now + min(minutes), late?.let { now + min(minutes + it) }, status)
    private fun options(vararg board: BoardRow, f: app.keepsky.core.model.Flight = mine, cancelled: Boolean = true, limit: Int = 5) = AlternateFlights.options(f, cancelled, board.toList(), now, limit)

    @Test fun `only for a flight of yours that is cancelled or two hours late`() {
        assertTrue(AlternateFlights.applies(mine, FlightPhase.Cancelled))
        assertTrue(AlternateFlights.applies(flight(delay = 120), FlightPhase.Scheduled))
        assertFalse(AlternateFlights.applies(flight(delay = 119), FlightPhase.Scheduled))
        assertFalse(AlternateFlights.applies(flight(delay = 200), FlightPhase.EnRoute))
        assertFalse(AlternateFlights.applies(flight(delay = 200).copy(friendName = "Asha"), FlightPhase.Scheduled))
        assertFalse(AlternateFlights.applies(flight(source = FlightSource.Sample), FlightPhase.Cancelled))
    }

    @Test fun `the same destination, soonest first, and your airline is marked`() {
        val o = options(row("AI 501", 300), row("XX 9", 90, to = DEL), row("CB 517", 120))
        assertEquals(listOf("CB 517", "AI 501"), o.map { it.row.number })
        assertEquals(listOf(true, false), o.map { it.sameAirline })
        assertNull(o[0].minutesEarlier)
    }

    @Test fun `leaves out your own, those that are gone and those too soon to reach`() {
        val o = options(row("CB515", 60), row("AI 1", 90, status = "Departed"), row("AI 2", 100, status = "Canceled"), row("AI 3", 20), row("AI 4", 150, status = "GateClosed"), row("AI 5", 200))
        assertEquals(listOf("AI 5"), o.map { it.row.number })
    }

    @Test fun `one plane under several numbers is one flight`() = assertEquals(1, options(row("AI 801", 180), row("UA 7001", 180), row("LH 9002", 180)).size)

    @Test fun `for a late flight only what leaves before it`() {
        val o = options(row("AI 1", 90), row("AI 2", 200, late = 60), row("AI 3", 230), f = flight("CB 515", delay = 180), cancelled = false)
        assertEquals(listOf("AI 1", "AI 3"), o.map { it.row.number })
        assertEquals(listOf(150, 10), o.map { it.minutesEarlier })
    }

    @Test fun `not more than asked for`() = assertEquals(listOf("AI 7", "AI 6", "AI 5"), options(*Array(8) { row("AI $it", 400 - it * 30) }, limit = 3).map { it.row.number })
}
