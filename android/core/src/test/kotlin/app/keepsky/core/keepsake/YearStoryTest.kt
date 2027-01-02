package app.keepsky.core.keepsake

import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.airport
import app.keepsky.core.flight.at
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.Flight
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
import java.time.Duration
import java.time.ZoneOffset
import java.util.Locale

private val JFK = airport("JFK", 40.6398, -73.7789, "UTC", country = "United States")
private val CDG = airport("CDG", 49.0097, 2.5479, "UTC", country = "France")
private val SIN = airport("SIN", 1.3644, 103.9915, "UTC", country = "Singapore")
private val now = at("2026-12-01T00:00:00Z")

/** A live flight that landed [late] minutes after its scheduled arrival. */
private fun flight(from: Airport, to: Airport, departs: String, late: Int = 0, source: FlightSource = FlightSource.Live, hours: Long = 8, airline: String = "Test"): Flight {
    val out = at("${departs}T10:00:00Z")
    val into = out + Duration.ofHours(hours)
    return Flight(id = departs, number = "XX 1", airlineName = airline, airlineIata = "XX", source = source,
        departure = Endpoint(from, out), arrival = Endpoint(to, into, actual = into + Duration.ofMinutes(late.toLong())))
}

class YearStoryTest {
    private val locale = Locale.getDefault()
    @Before fun english() = Locale.setDefault(Locale.UK)
    @After fun back() = Locale.setDefault(locale)

    private val flights = listOf(
        flight(LHR, JFK, "2025-05-01"), flight(JFK, LHR, "2025-05-10"), flight(LHR, CDG, "2026-02-01", hours = 1), flight(CDG, LHR, "2026-02-05", hours = 1),
        flight(LHR, SIN, "2026-06-01", late = 40, hours = 13),
    )
    private fun story(year: Int, all: List<Flight> = flights) = YearStory.of(year, all, now)

    // Landing on time

    private fun onTime(vararg f: Flight) = story(2026, f.toList()).onTime

    @Test fun `fifteen minutes late still counts as on time`() {
        val s = onTime(flight(LHR, JFK, "2026-01-10", late = 15), flight(LHR, JFK, "2026-02-10", late = 16), flight(JFK, LHR, "2026-03-10", late = -20))!!
        assertEquals(2, s.count)
        assertEquals(3, s.total)
        assertEquals(67, s.percent)
    }

    @Test fun `flights typed by hand and cancelled ones say nothing about being on time`() {
        assertNull(onTime(flight(LHR, JFK, "2026-01-10", late = 90, source = FlightSource.Manual)))
        val s = onTime(flight(LHR, JFK, "2026-01-10", late = 120).copy(phase = FlightPhase.Cancelled), flight(LHR, JFK, "2026-02-10"))!!
        assertEquals(1, s.total)
        assertEquals(100, s.percent)
        assertNull(onTime())
    }

    // The year

    @Test fun `only the chosen year is counted`() {
        val s = story(2026)
        assertEquals(3, s.book.count)
        assertEquals(YearStory.OnTime(2, 3), s.onTime)
    }

    @Test fun `new airports and countries are those not visited before`() {
        val s = story(2026)
        assertTrue(s.hasEarlierFlights)
        assertEquals(listOf("CDG", "SIN"), s.newAirports.map { it.code })
        assertEquals(listOf("France", "Singapore"), s.newCountries)
    }

    @Test fun `the first year has nothing to compare with`() {
        val s = story(2025)
        assertFalse(s.hasEarlierFlights)
        assertEquals(setOf("LHR", "JFK"), s.newAirports.map { it.code }.toSet())
        assertNull(s.recap(true)!!.newThisYear)
        assertEquals("2 airports", s.cards(false).first { it.eyebrow == "Places" }.big)
    }

    @Test fun `flights still to come do not count`() {
        val future = flight(LHR, SIN, "2027-01-01")
        assertEquals(3, story(2026, flights + future).book.count)
        assertTrue(story(2027, listOf(future)).isEmpty)
        assertTrue(story(2027, listOf(future)).cards(false).isEmpty())
    }

    @Test fun `sample trips are never added to your own`() {
        val sample = flight(LHR, SIN, "2025-03-01", source = FlightSource.Sample)
        assertFalse(story(2025, flights + sample).book.isSample)
        assertEquals(2, story(2025, flights + sample).book.count)
        // Nor do they make a place one you had been to before.
        assertEquals(listOf("CDG", "SIN"), story(2026, flights + sample).newAirports.map { it.code })
        assertTrue(story(2025, listOf(sample)).book.isSample)
    }

    @Test fun `pages skip what the year cannot say`() {
        // Distance, hours, the route flown twice, longest, most delayed, places, punctuality, the prints and the recap.
        assertEquals(
            listOf("Distance", "Time", "Most-flown route", "Longest flight", "Most delayed", "Places", "Punctuality", "Keepsky Prints", "Year in review"),
            story(2026).cards(false).map { it.eyebrow },
        )
        val thin = story(2026, listOf(flight(LHR, SIN, "2026-06-01", source = FlightSource.Manual))).cards(false)
        assertEquals(listOf("Distance", "Time", "Longest flight", "Places", "Keepsky Prints", "Year in review"), thin.map { it.eyebrow })
        assertEquals("1 airport", story(2026, listOf(flight(SIN, SIN, "2026-06-01"))).cards(false).first { it.eyebrow == "Places" }.big)
        assertTrue(story(2024).cards(false).isEmpty())
    }

    @Test fun `figures count up to exactly what the page says`() {
        for (card in story(2026).cards(true)) card.count?.let { assertEquals(card.big, card.counted(it)) }
    }

    @Test fun `every path is on the page of prints`() {
        val visual = story(2026).cards(false).first { it.eyebrow == "Keepsky Prints" }.visual as StoryCard.Visual.Contrails
        assertEquals(3, visual.paths.size)
    }

    // The recap

    private val mixed = listOf(
        flight(LHR, JFK, "2025-05-01", airline = "Old Air"), flight(LHR, CDG, "2026-02-01", late = 20, hours = 1, airline = "Old Air"),
        flight(CDG, LHR, "2026-02-05", hours = 1, airline = "Old Air"), flight(LHR, SIN, "2026-06-01", late = 95, hours = 13, airline = "New Air"),
        flight(SIN, LHR, "2026-06-20", late = 200, source = FlightSource.Manual, hours = 13, airline = "New Air"),
    )

    @Test fun `the most delayed flight has real times and a real delay`() {
        // The 200 minutes of the flight typed by hand aren't real data; the 95 are.
        assertEquals("SIN", story(2026, mixed).mostDelayed!!.arrival.airport.code)
        assertNull(story(2026, listOf(flight(LHR, CDG, "2026-02-01", late = 14))).mostDelayed)
    }

    @Test fun `top routes count both directions, most first`() {
        val s = story(2026, mixed)
        assertEquals(listOf("CDG ⇄ LHR" to 2, "LHR ⇄ SIN" to 2), s.topRoutes())
        assertEquals(1, s.topRoutes(1).size)
        val route = s.cards(false).first { it.eyebrow == "Most-flown route" }
        assertEquals("CDG ⇄ LHR", route.big)
        assertEquals(2, (route.visual as StoryCard.Visual.Ranking).rows.size)
    }

    @Test fun `the recap has every total, the records and what was new`() {
        val s = story(2026, mixed)
        val r = s.recap(false)!!
        assertEquals(listOf("Distance", "Hours", "Airports", "Countries", "Airlines", "On time"), r.totals.map { it.label })
        assertEquals(listOf("3", "3", "2"), r.totals.subList(2, 5).map { it.value })
        assertEquals(listOf("Longest flight", "Most delayed"), r.records.map { it.label })
        assertTrue(r.records[1].value, r.records[1].value.startsWith("LHR → SIN"))
        assertEquals("CDG ⇄ LHR · 2 flights", r.topRoutes[0])
        assertEquals("2 new airports, 2 new countries, 1 new airline", r.newThisYear)
        assertTrue(r.speech, r.speech.startsWith("2026 in review. 4 flights. "))
        assertTrue(r.speech, "Top routes" in r.speech)
        assertNull(story(2024, mixed).recap(false))
        assertNotNull(s.cards(false).last().visual as StoryCard.Visual.Recap)
    }

    @Test fun `all time counts every year and calls nothing new`() {
        val all = YearStory.allTime(mixed, now)
        assertEquals(5, all.book.count)
        assertNull(all.recap(false)!!.newThisYear)
        assertTrue(all.recap(false)!!.speech.startsWith("5 flights. "))
        assertTrue(all.cards(false).isEmpty())
        assertNull(YearStory.allTime(emptyList(), now).recap(false))
    }

    // The period on a shared card

    @Test fun eachEndOfTheYearIsInItsOwnAirportsTime() = assertEquals(
        "January – December 2026",
        Period.label(at("2026-01-10T10:00:00Z"), at("2027-01-01T04:00:00Z"), true, java.time.ZoneId.of("Asia/Kolkata"), java.time.ZoneId.of("America/Los_Angeles"), Locale.UK),
    )

    private fun period(a: String, b: String, hide: Boolean) = Period.label(at("${a}T10:00:00Z"), at("${b}T10:00:00Z"), hide, ZoneOffset.UTC, locale = Locale.UK)

    @Test fun `hidden dates show only months and the year`() {
        assertEquals("March – November 2026", period("2026-03-14", "2026-11-22", true))
        assertEquals("March 2026", period("2026-03-14", "2026-03-22", true))
        assertEquals("March 2025 – November 2026", period("2025-03-14", "2026-11-22", true))
        assertEquals("2026年3月 – 11月", Period.label(at("2026-03-14T10:00:00Z"), at("2026-11-22T10:00:00Z"), true, ZoneOffset.UTC, locale = Locale.JAPAN))
    }

    @Test fun `exact dates show the days, in either order`() {
        assertEquals("14 Mar 2026 – 22 Nov 2026", period("2026-03-14", "2026-11-22", false))
        assertEquals(period("2026-03-14", "2026-11-22", true), period("2026-11-22", "2026-03-14", true))
    }
}
