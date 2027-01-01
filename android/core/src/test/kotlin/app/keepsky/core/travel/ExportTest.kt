package app.keepsky.core.travel

import app.keepsky.core.flight.DEL
import app.keepsky.core.flight.JFK
import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.T0
import app.keepsky.core.flight.departure
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import app.keepsky.core.flight.min
import app.keepsky.core.model.FlightSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportTest {
    @Test fun oneLineForEachFlightOldestFirst() {
        val later = flight("BA 178", JFK, LHR, T0 + hours(72), hours(7), id = "2")
        val lines = FlightCsv.export(listOf(later, flight(delay = 25, gate = "B12").copy(seat = "12A"), flight(source = FlightSource.Sample))).trim().lines()
        assertEquals(3, lines.size)
        assertTrue(lines[0], lines[0].startsWith("Date,Flight number,From,To,Dep time,Arr time,"))
        // 10:25 UTC is 11:25 in London in June; eight hours after ten is two in the afternoon in New York.
        assertTrue(lines[1], lines[1].startsWith("\"2026-06-01\",\"BA 117\",\"LHR\",\"JFK\",\"2026-06-01T11:25\",\"2026-06-01T14:00\",\"Test Air\""))
        assertTrue(lines[1], "\"12A\"" in lines[1] && "\"B12\"" in lines[1] && "\"25\"" in lines[1])
        assertEquals(18, lines[1].split("\",\"").size)
    }

    @Test fun aCellCanNotRunAsAFormula() {
        fun note(text: String) = FlightCsv.export(listOf(flight().copy(notes = text))).trim().lines().drop(1).joinToString("\n").substringAfterLast(",\"")
        assertEquals("'=1+1\"", note("=1+1"))
        assertEquals("'-cmd\"", note("-cmd"))
        assertEquals("-5\"", note("-5"))
        assertEquals("said \"\"hi\"\"\"", note("said \"hi\""))
    }

    @Test fun theCalendarGetsThePlaceAndTheLatestTimes() {
        val f = flight(delay = 20).departure { copy(terminal = "T5", airport = airport.copy(name = "Heathrow Airport")) }
        val e = CalendarEvent.of(f, "notes")
        assertEquals("✈︎ BA 117 LHR → JFK", e.title)
        assertEquals(T0 + min(20) to T0 + hours(8), e.start to e.end)
        assertEquals("Europe/London", e.zone.id)
        assertEquals("Heathrow Airport, Terminal 5", e.place)
    }

    @Test fun terminalNames() {
        assertEquals(listOf("5", "2", "International", "Terminal"), listOf("T5", "Terminal 2", "International", "Terminal").map(Places::bareTerminal))
        assertNull(Places.terminalLabel("  "))
        assertEquals("Terminal 5, DEL", Places.destinationName(DEL, "T5"))
        assertEquals("Terminal 1" to "DEL", Places.shortTarget(DEL, "Terminal 1") to Places.shortTarget(DEL, null))
    }
}
