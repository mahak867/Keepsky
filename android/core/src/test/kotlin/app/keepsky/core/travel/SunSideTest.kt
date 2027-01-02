package app.keepsky.core.travel

import app.keepsky.core.flight.DEL
import app.keepsky.core.flight.JFK
import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.at
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.min
import app.keepsky.core.model.Aircraft
import app.keepsky.core.model.Coord
import app.keepsky.core.travel.SunSide.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SunSideTest {
    private val blr = Coord(13.1979, 77.7063)
    private val bom = Coord(19.0887, 72.8679)
    private fun plan(from: Coord, to: Coord, takeoff: String, minutes: Int) = SunSide.plan(from, to, at(takeoff), at(takeoff) + min(minutes))
    private fun made(left: Int, right: Int, other: Int = 0) = SunSide.Plan(left, right, other, 0, emptyList())

    @Test fun bearingFromTheNose() {
        assertEquals(20.0, SunSide.relativeBearing(10.0, 350.0), 0.0001)
        assertEquals(-20.0, SunSide.relativeBearing(350.0, 10.0), 0.0001)
        assertEquals(listOf(Side.Right, Side.Left, null, null), listOf(90.0, -90.0, 5.0, 180.0).map(SunSide::side))
    }

    @Test fun seats() {
        assertEquals(Side.Left, SunSide.seatSide("14A", false))
        assertEquals(Side.Right, SunSide.seatSide("14f", false))
        assertNull(SunSide.seatSide("40E", true))
        assertEquals(Side.Right, SunSide.seatSide("40K", true))
        assertNull(SunSide.seatSide(null, false))
        assertTrue(SunSide.isWindow("14F", false) && SunSide.isWindow("40L", true))
        assertFalse(SunSide.isWindow("40F", true) || SunSide.isWindow("12C", false) || SunSide.isWindow("12", false))
    }

    @Test fun mainSide() = assertEquals(listOf(Side.Left, null, null), listOf(made(50, 10), made(30, 25), made(10, 5)).map { it.mainSide })

    @Test fun northThroughIndiaInTheMorningHasTheSunOnTheRight() {
        val p = plan(blr, DEL.coord, "2026-12-13T02:00:00Z", 150)
        assertTrue("$p", p.rightMinutes > 100 && p.leftMinutes < 10)
        assertEquals(Side.Right, p.mainSide)
    }

    @Test fun aNightFlightIsDark() {
        val p = plan(blr, DEL.coord, "2026-12-13T18:00:00Z", 150)
        assertTrue("$p", p.darkMinutes > 140 && p.sunnyMinutes == 0 && p.mainSide == null)
        assertEquals("The sun is down for the whole flight", p.headline)
    }

    @Test fun westOverTheAtlanticInWinterHasTheSunOnTheLeft() {
        val p = plan(LHR.coord, JFK.coord, "2026-12-13T11:00:00Z", 480)
        assertTrue("$p", p.leftMinutes > 400)
        assertEquals("Sun mostly on the left side", p.headline)
    }

    @Test fun anEveningFlightSeesTheSunset() {
        val p = plan(DEL.coord, bom, "2026-12-13T11:30:00Z", 120)
        assertFalse(p.events.first().sunrise)
        assertTrue(p.darkMinutes > 30)
        assertTrue(SunSide.eventText(p.events.first(), at("2026-12-13T11:30:00Z")).startsWith("Sunset about "))
    }

    @Test fun nonsenseTimesGiveNothing() = assertEquals(0, plan(blr, bom, "2026-12-13T11:30:00Z", -10).sunnyMinutes)

    @Test fun saysWhatYourSeatGets() {
        val f = flight().copy(aircraft = Aircraft(model = "Airbus A320"))
        assertEquals("Seat 14A is a window on the left, the sunny side. Keep the blind handy.", SunSide.seatText(f.copy(seat = "14A"), made(50, 10)))
        assertEquals("Seat 14F is a window on the right, the shady side.", SunSide.seatText(f.copy(seat = "14F"), made(50, 10)))
        assertEquals("Seat 14F is a window on the right.", SunSide.seatText(f.copy(seat = "14F"), made(30, 25)))
        assertNull(SunSide.seatText(f.copy(seat = "14C"), made(50, 10)))
        assertNull(SunSide.seatText(f.copy(seat = "14A"), made(0, 0)))
        assertNull(SunSide.seatText(f, made(50, 10)))
        assertTrue("a long route without an aircraft yet", SunSide.isWide(flight()))
    }
}
