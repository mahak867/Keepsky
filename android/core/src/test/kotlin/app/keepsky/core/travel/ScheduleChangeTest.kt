package app.keepsky.core.travel

import app.keepsky.core.flight.AlertPolicy
import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.Settings
import app.keepsky.core.flight.T0
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import app.keepsky.core.flight.min
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightEvent
import app.keepsky.core.model.FlightSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleChangeTest {
    /** Moved by so many minutes at both ends, noticed so many days ahead. */
    private fun moved(by: Int, days: Int, arrival: Int = by, from: String = "United Kingdom", to: String = "United Kingdom"): Flight = flight().let { f ->
        f.copy(
            source = FlightSource.Live,
            departure = f.departure.copy(airport = f.departure.airport.copy(country = from), revised = f.departure.scheduled + min(by)),
            arrival = f.arrival.copy(airport = f.arrival.airport.copy(country = to), revised = f.arrival.scheduled + min(arrival)),
            events = listOf(FlightEvent(f.departure.scheduled - hours(24 * days), if (by > 0) EventKind.Delay else EventKind.Earlier, "moved")),
        )
    }

    @Test fun `a move well ahead is a change, one on the day is a delay`() {
        val c = ScheduleChange.of(moved(180, 20))!!
        assertEquals(listOf(180, 180, 20), listOf(c.departure, c.arrival, c.noticeDays))
        assertEquals("Departs 3h 00m later than booked", c.headline)
        assertNull("a nudge", ScheduleChange.of(moved(10, 20)))
        assertNull("the same day", ScheduleChange.of(moved(180, 0)))
        assertNull("typed by hand", ScheduleChange.of(moved(180, 20).copy(source = FlightSource.Manual)))
        val again = moved(300, 20).let { it.copy(events = it.events + FlightEvent(it.departure.scheduled - hours(3), EventKind.Delay, "late")) }
        assertNull("late on top of it, on the day", ScheduleChange.of(again))
    }

    @Test fun `no compensation for a delay is promised for a change weeks ahead`() {
        val f = moved(300, 20, from = "France", to = "Spain")
        assertTrue(PassengerRights.assess(f).isEmpty())
        assertTrue("EU rules name only an earlier departure", ScheduleChange.of(f)!!.rights(f).isEmpty())
    }

    @Test fun `US rules draw the line at three and six hours`() {
        fun said(by: Int, to: String) = moved(by, 30, from = "United States", to = to).let { ScheduleChange.of(it)!!.rights(it).single().headline }
        assertEquals("You may get a full refund", said(180, "United States"))
        assertEquals("A refund is up to the airline", said(180, "India"))
        assertEquals("You may get a full refund", said(-360, "India"))
    }

    @Test fun `EU rules treat an hour earlier as a cancellation, and pay by notice`() {
        fun finding(by: Int, days: Int, arrival: Int = by) = moved(by, days, arrival, from = "France", to = "Spain").let { ScheduleChange.of(it)!!.rights(it).singleOrNull() }
        assertNull(finding(-60, 5))
        assertNull("14 days' notice", finding(-180, 14)!!.amount)
        assertNull("up to two hours earlier with a week's notice", finding(-120, 8)!!.amount)
        assertTrue(finding(-121, 8)!!.amount!! > 0)
        assertTrue("up to one hour only, days before", finding(-90, 3)!!.amount!! > 0)
    }

    @Test fun `the alert speaks of new times, not of a delay`() {
        val f = moved(180, 20)
        val alert = AlertPolicy.alert(f.events, f, f.copy(departure = f.departure.copy(revised = null)), Settings(), true, mutableMapOf(), T0 - hours(24 * 20), LHR.zone)!!
        assertEquals("${f.number} has new times", alert.title)
        assertTrue(alert.body, "was" in alert.body && "min" !in alert.body)
    }

    @Test fun `the morning summary comes at seven, or three hours before`() {
        val f = flight(gate = "B12")
        val r = AlertPolicy.reminders(f, Settings(), T0 - hours(30), LHR.zone).single { it.id.endsWith("-morning") }
        val seven = T0.atZone(LHR.zone).toLocalDate().atTime(7, 0).atZone(LHR.zone).toInstant()
        assertEquals(minOf(seven, T0 - hours(3)), r.at)
        assertTrue(r.title, r.title.startsWith("Today: ${f.number} to "))
        assertTrue(r.body, "Gate B12." in r.body && r.body.startsWith("Departs LHR at "))
        assertTrue(AlertPolicy.reminders(f, Settings(morningSummary = false), T0 - hours(30), LHR.zone).none { it.id.endsWith("-morning") })
    }
}
