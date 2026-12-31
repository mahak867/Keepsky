package app.keepsky.core.travel

import app.keepsky.core.data.AirlineDirectory
import app.keepsky.core.flight.airport
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.min
import app.keepsky.core.flight.reported
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightEvent
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.travel.PassengerRights.Regime
import app.keepsky.core.travel.PassengerRights.Situation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PassengerRightsTest {
    private fun s(
        cancelled: Boolean = false, late: Int = 0, km: Int, block: Int, from: String, to: String, airline: String? = null, notice: Double? = null, hour: Int = 10,
    ) = Situation(cancelled, late, late, km.toDouble(), block, from, to, airline, notice, hour)

    private fun find(r: Regime, s: Situation) = PassengerRights.assess(s).firstOrNull { it.regime == r }
    private fun india(cancelled: Boolean = false, late: Int = 0, block: Int = 165, notice: Double? = null, hour: Int = 10) =
        find(Regime.Dgca, s(cancelled, late, 1700, block, "India", "India", notice = notice, hour = hour))

    @Test fun shortDelaysShowNothing() {
        assertTrue(PassengerRights.assess(s(late = 90, km = 1700, block = 160, from = "India", to = "India")).isEmpty())
        assertTrue(PassengerRights.assess(s(late = 119, km = 900, block = 100, from = "France", to = "Spain")).isEmpty())
    }

    @Test fun aRouteNoRuleCoversShowsNothing() =
        assertTrue(PassengerRights.assess(s(true, km = 5840, block = 440, from = "United Arab Emirates", to = "Singapore", airline = "AE")).isEmpty())

    @Test fun indianCapsFollowTheFlightTime() =
        assertEquals(listOf(5_000, 7_500, 10_000), listOf(55, 100, 165).map { india(true, block = it, notice = 3.0)?.amount })

    @Test fun indiaOwesNoCashWithADayOfNotice() {
        val f = india(true, notice = 30.0)
        assertNotNull(f)
        assertNull(f?.amount)
        assertEquals("unknown notice still quotes the cap", 10_000, india(true)?.amount)
        // Noticed 3 hours ahead, maybe told a day before that: nothing is claimed about when.
        assertTrue(india(true, notice = 3.0)!!.items.any { "₹10,000" in it && "if you were told less than 24 hours ahead" in it })
    }

    @Test fun indianMealsDependOnTheFlightTime() {
        assertNotNull(india(late = 125, block = 150))
        assertNull(india(late = 130, block = 200))
        assertNotNull(india(late = 185, block = 200))
    }

    @Test fun aLongIndianDelayOffersARefundAndAHotel() {
        val f = india(late = 400, hour = 22)
        assertEquals("meals, refund or alternate, hotel, no cash", 4, f?.items?.size)
        assertNull(f?.amount)
    }

    @Test fun theIndianRulesAreForFlightsWithinIndia() =
        assertNull(find(Regime.Dgca, s(true, km = 2700, block = 230, from = "India", to = "United Arab Emirates", airline = "IN")))

    @Test fun euBands() {
        assertEquals(250, find(Regime.Eu261, s(late = 200, km = 1240, block = 140, from = "Netherlands", to = "Spain"))?.amount)
        assertEquals("within the EU it is never the long band", 400, find(Regime.Eu261, s(late = 200, km = 3700, block = 300, from = "Portugal", to = "Finland"))?.amount)
        assertEquals(600, find(Regime.Eu261, s(late = 300, km = 6700, block = 520, from = "Germany", to = "India"))?.amount)
        assertEquals("half between three and four hours", 300, find(Regime.Eu261, s(late = 200, km = 6700, block = 520, from = "Germany", to = "India"))?.amount)
    }

    @Test fun intoTheEuOnlyOnAnEuAirline() {
        fun into(airline: String?) = find(Regime.Eu261, s(late = 200, km = 6700, block = 520, from = "India", to = "Germany", airline = airline))
        assertNotNull(into("DE"))
        assertNull(into("IN"))
        assertNull(into(null))
    }

    @Test fun euCancellationWithTwoWeeksNotice() {
        fun told(hours: Double) = find(Regime.Eu261, s(true, km = 1000, block = 120, from = "France", to = "Italy", notice = hours))
        assertNotNull(told(15.0 * 24))
        assertNull(told(15.0 * 24)?.amount)
        assertEquals(250, told(48.0)?.amount)
    }

    @Test fun belowThreeHoursThereIsCareButNoCash() {
        val f = find(Regime.Eu261, s(late = 150, km = 1000, block = 120, from = "France", to = "Italy"))
        assertEquals("Care while you wait", f?.headline)
        assertNull(f?.amount)
    }

    @Test fun ukAmountsAndCoverage() {
        assertEquals(260, find(Regime.Uk261, s(late = 200, km = 5550, block = 480, from = "United Kingdom", to = "United States"))?.amount)
        assertEquals(520, find(Regime.Uk261, s(late = 260, km = 5550, block = 480, from = "United Kingdom", to = "United States"))?.amount)
        assertEquals(350, find(Regime.Uk261, s(late = 200, km = 2400, block = 210, from = "United Kingdom", to = "Morocco"))?.amount)
        assertNotNull(find(Regime.Uk261, s(late = 260, km = 5550, block = 480, from = "United States", to = "United Kingdom", airline = "GB")))
        assertNull(find(Regime.Uk261, s(late = 260, km = 5550, block = 480, from = "United States", to = "United Kingdom", airline = "US")))
        val fromFrance = s(late = 200, km = 400, block = 75, from = "France", to = "United Kingdom", airline = "GB")
        assertNull(find(Regime.Uk261, fromFrance))
        assertNotNull(find(Regime.Eu261, fromFrance))
    }

    @Test fun usRefunds() {
        assertNotNull(find(Regime.UsDot, s(late = 185, km = 1500, block = 200, from = "United States", to = "United States")))
        assertNull(find(Regime.UsDot, s(late = 185, km = 5550, block = 480, from = "United States", to = "United Kingdom")))
        assertNotNull(find(Regime.UsDot, s(late = 365, km = 5550, block = 480, from = "United States", to = "United Kingdom")))
        assertNotNull(find(Regime.UsDot, s(true, km = 1500, block = 200, from = "United States", to = "United States")))
        assertNull(find(Regime.UsDot, s(late = 365, km = 1500, block = 200, from = "United States", to = "United States"))?.amount)
    }

    @Test fun oneFlightCanHaveSeveralRules() = assertEquals(
        listOf(Regime.Uk261, Regime.UsDot),
        PassengerRights.assess(s(late = 400, km = 5550, block = 480, from = "United Kingdom", to = "United States")).map { it.regime },
    )

    // From a flight

    private val blr = airport("BLR", 13.1979, 77.7063, "Asia/Kolkata", "Bengaluru", "India")
    private val del = airport("DEL", 28.5665, 77.1031, "Asia/Kolkata", "Delhi", "India")
    private val leaves = Instant.ofEpochSecond(1_780_000_000)

    private fun cancelled(): Flight = flight("6E 2131", blr, del, leaves, min(165)).copy(airlineIata = "6E").reported(FlightPhase.Cancelled)
        .copy(events = listOf(FlightEvent(leaves - min(120), EventKind.Cancelled, "Cancelled")))

    @Test fun readsTheNoticeFromTheCancellation() {
        val s = PassengerRights.situation(cancelled())
        assertEquals(2.0, s.cancellationNoticeHours!!, 0.01)
        assertEquals(165, s.blockMinutes)
        assertEquals("IN", s.airlineCountry)
        assertEquals(10_000, PassengerRights.assess(cancelled()).first().amount)
    }

    @Test fun theClaimLeavesOutSeatAndBookingCode() {
        val f = cancelled().copy(seat = "12C", bookingCode = "QX7ZPL")
        val text = PassengerRights.claimSummary(f, PassengerRights.assess(f))
        assertTrue(text, listOf("6E 2131", "cancelled", "DGCA").all { it in text })
        assertFalse(text, "12C" in text || "QX7ZPL" in text)
    }

    @Test fun findsAirlinesByEitherCode() {
        assertEquals("IndiGo", AirlineDirectory.airline("igo")?.name)
        assertEquals("GB", AirlineDirectory.airline(" u2 ")?.country)
        assertEquals("Fly91", AirlineDirectory.airline("IC")?.name)
        assertNull(AirlineDirectory.airline("-"))
        assertTrue(AirlineDirectory.all.size > 150 && AirlineDirectory.all.all { it.country.length == 2 && it.iata.length == 2 })
    }
}
