package app.keepsky.core.passport

import app.keepsky.core.flight.airport
import app.keepsky.core.flight.at
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.min
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

private fun place(code: String, country: String, lat: Double, lon: Double, tz: String) = airport(code, lat, lon, tz, code, country)

private val LHR = place("LHR", "United Kingdom", 51.47, -0.4543, "Europe/London")
private val JFK = place("JFK", "United States", 40.6398, -73.7789, "America/New_York")
private val SFO = place("SFO", "United States", 37.619, -122.375, "America/Los_Angeles")
private val LAX = place("LAX", "United States", 33.9425, -118.408, "America/Los_Angeles")
private val NRT = place("NRT", "Japan", 35.765, 140.386, "Asia/Tokyo")
private val HKG = place("HKG", "Hong Kong", 22.308, 113.918, "Asia/Hong_Kong")
private val SIN = place("SIN", "Singapore", 1.3644, 103.9915, "Asia/Singapore")
private val SYD = place("SYD", "Australia", -33.9461, 151.1772, "Australia/Sydney")
private val CDG = place("CDG", "France", 49.0097, 2.5479, "Europe/Paris")
private val FRA = place("FRA", "Germany", 50.0333, 8.5706, "Europe/Berlin")
private val MAD = place("MAD", "Spain", 40.4719, -3.5626, "Europe/Madrid")
private val GRU = place("GRU", "Brazil", -23.4356, -46.4731, "America/Sao_Paulo")

class AchievementsTest {
    private val now = at("2027-06-01T00:00:00Z")
    private var made = 0

    private fun fly(from: Airport, to: Airport, departs: String, hours: Double = 3.0, late: Int = 0, source: FlightSource = FlightSource.Live, airline: String = "XX") =
        fly(from, to, at(departs), hours, late, source, airline)

    private fun fly(from: Airport, to: Airport, departs: Instant, hours: Double = 3.0, late: Int = 0, source: FlightSource = FlightSource.Live, airline: String = "XX"): Flight {
        val block = Duration.ofSeconds((hours * 3600).toLong())
        val f = flight("$airline 1", from, to, departs, block, source, id = "f%03d".format(made++)).copy(airlineIata = airline)
        return f.copy(arrival = f.arrival.copy(actual = departs + block + min(late)))
    }

    /** One a day from the first of January. */
    private fun series(n: Int, make: (Int, Instant) -> Flight) = (0 until n).map { make(it, at("2027-01-01T10:00:00Z") + Duration.ofDays(it.toLong())) }
    private fun board(all: List<Flight>) = Achievements.evaluate(all, now)
    private fun board(vararg all: Flight) = board(all.toList())

    // Levels

    @Test fun airportsNeedFiveThenTen() {
        val two = listOf(fly(LHR, JFK, "2027-01-01T10:00:00Z"), fly(SFO, NRT, "2027-01-02T10:00:00Z"))
        var b = board(two)[BadgeFamily.Airports]
        assertEquals(4.0, b.value, 0.0)
        assertFalse(b.isUnlocked)
        assertEquals(0.8, b.progress, 1e-9)
        val more = two + fly(HKG, SIN, "2027-01-03T10:00:00Z")
        b = board(more)[BadgeFamily.Airports]
        assertEquals(1, b.level)
        assertEquals("the flight that reached five earns it", more[2].id to more[2].arrival.best, b.earned.first().let { it.flightId to it.at })
        assertEquals(10.0 to 0.6, b.next to b.progress)
        assertEquals("6 of 10", b.status(false))
    }

    @Test fun levelsClimbAndEveryOneHasWords() {
        for (f in BadgeFamily.entries) {
            assertEquals(f.levels.sorted(), f.levels.toList())
            assertTrue(f.title.isNotEmpty() && f.howToEarn.isNotEmpty())
            for (l in 1..f.levels.size) assertTrue(f.caption(l, false).isNotEmpty() && f.caption(l, true).isNotEmpty())
            assertEquals(f, BadgeFamily.of(f.id))
        }
        assertEquals(17, BadgeFamily.entries.map { it.id }.toSet().size)
        assertEquals(BadgeFamily.entries.sumOf { it.levels.size }, board().total)
    }

    @Test fun onceAroundTheEarth() {
        val fs = series(3) { i, d -> if (i % 2 == 0) fly(LHR, SYD, d, 22.0) else fly(SYD, LHR, d, 23.0) }
        val b = board(fs)[BadgeFamily.Distance]
        assertEquals(listOf(fs[0].id, fs[2].id), b.earned.map { it.flightId })
        assertTrue(b.value > GeoMath.EARTH_CIRCUMFERENCE_KM)
    }

    @Test fun oneFlightCanEarnSeveralLevels() {
        val b = board(fly(LHR, SYD, "2027-01-01T10:00:00Z", 22.0))[BadgeFamily.Longest]
        assertEquals(5, b.level)
        assertNull(b.next)
        assertEquals(1.0, b.progress, 0.0)
        assertEquals("All levels earned", b.status(true))
    }

    @Test fun countriesContinentsAndAirlines() {
        val b = board(
            fly(LHR, JFK, "2027-01-01T10:00:00Z", airline = "AA"), fly(JFK, GRU, "2027-01-03T10:00:00Z", airline = "BB"),
            fly(GRU, MAD, "2027-01-05T10:00:00Z", airline = "aa"), fly(MAD, SIN, "2027-01-07T10:00:00Z", airline = "CC"),
        )
        assertEquals(listOf(5.0, 4.0, 3.0), listOf(BadgeFamily.Countries, BadgeFamily.Continents, BadgeFamily.Airlines).map { b[it].value })
        assertEquals(2, b[BadgeFamily.Countries].level)
    }

    @Test fun theOrderOfTheListDoesNotMatter() {
        val fs = series(6) { i, d -> if (i % 2 == 0) fly(LHR, JFK, d, 7.0) else fly(JFK, LHR, d, 7.0) }
        assertEquals(board(fs), board(fs.reversed()))
    }

    // What counts

    @Test fun cancelledAndComingFlightsDoNotCount() {
        val b = board(fly(LHR, JFK, "2027-01-01T10:00:00Z").copy(phase = FlightPhase.Cancelled), fly(LHR, SYD, "2027-07-01T10:00:00Z", 22.0))
        assertTrue(b.earned.isEmpty())
    }

    @Test fun samplesCountOnlyWhileThereIsNothingOfYours() {
        val samples = series(30) { _, d -> fly(SFO, NRT, d, 11.0, source = FlightSource.Sample) }
        assertTrue(board(samples).isSample)
        assertEquals(30.0, board(samples)[BadgeFamily.Flights].value, 0.0)
        val mine = board(samples + fly(LHR, JFK, "2027-01-01T10:00:00Z"))
        assertFalse(mine.isSample)
        assertEquals(listOf(1.0, 0.0), listOf(BadgeFamily.Flights, BadgeFamily.DateLine).map { mine[it].value })
    }

    // Being on time

    @Test fun theBestRunIsKept() {
        val late = listOf(0, 5, 15, 40, 0, -3, 10, 0, 2)
        val fs = series(late.size) { i, d -> fly(CDG, FRA, d, 1.2, late[i]) }
        val b = board(fs)[BadgeFamily.OnTime]
        assertEquals(5.0, b.value, 0.0)
        assertEquals(listOf(fs[2].id, fs[8].id), b.earned.map { it.flightId })
        assertEquals(3.0, board(series(4) { i, d -> fly(CDG, FRA, d, 1.2, if (i == 3) 120 else 0) })[BadgeFamily.OnTime].value, 0.0)
    }

    @Test fun typedTimesNeitherAddNorBreak() {
        val kinds = listOf(0 to FlightSource.Live, 0 to FlightSource.Live, 90 to FlightSource.Manual, 0 to FlightSource.Manual, 0 to FlightSource.Live)
        val fs = series(kinds.size) { i, d -> fly(CDG, FRA, d, 1.2, kinds[i].first, kinds[i].second) }
        assertEquals(3.0 to fs[4].id, board(fs)[BadgeFamily.OnTime].let { it.value to it.earned.first().flightId })
    }

    @Test fun earlyAndVeryLate() {
        val b = board(
            fly(CDG, FRA, "2027-01-01T10:00:00Z", late = -12), fly(CDG, FRA, "2027-01-02T10:00:00Z", late = -9),
            fly(CDG, FRA, "2027-01-03T10:00:00Z", late = 185), fly(CDG, FRA, "2027-01-04T10:00:00Z", late = 400, source = FlightSource.Manual),
        )
        assertEquals(listOf(1.0, 1.0), listOf(BadgeFamily.Early, BadgeFamily.LongDelay).map { b[it].value })
    }

    // Journeys

    @Test fun linesOnTheMap() {
        fun f(a: Airport, b: Airport) = fly(a, b, "2027-01-01T10:00:00Z", 11.0)
        fun date(a: Airport, b: Airport) = Traits.crossesDateLine(Traits.path(f(a, b)))
        assertEquals(listOf(true, true, false, false), listOf(date(SFO, NRT), date(SYD, LAX), date(LHR, JFK), date(HKG, SYD)))
        assertEquals(listOf(true, true, false), listOf(f(SIN, SYD), f(GRU, MAD), f(LHR, SIN)).map(Traits::crossesEquator))
        assertEquals(listOf(true, false), listOf(f(JFK, HKG), f(LHR, LAX)).map { Traits.isPolar(Traits.path(it)) })
    }

    @Test fun nightsAndMorningsAreTheAirportsOwn() {
        // 22:30 in New York is 03:30 UTC in January; 06:15 in Paris is 05:15.
        assertTrue(Traits.isRedEye(fly(JFK, LHR, "2027-01-11T03:30:00Z", 7.0)))
        assertFalse("too short", Traits.isRedEye(fly(JFK, LHR, "2027-01-11T03:30:00Z", 3.0)))
        assertFalse("six in the evening", Traits.isRedEye(fly(JFK, LHR, "2027-01-10T23:00:00Z", 7.0)))
        assertTrue(Traits.isDawnDeparture(fly(CDG, FRA, "2027-01-10T05:15:00Z")))
        assertFalse(Traits.isDawnDeparture(fly(CDG, FRA, "2027-01-10T06:15:00Z")))
    }

    @Test fun oneRouteBothWaysCountsOnce() {
        val fs = listOf(LHR to JFK, LHR to JFK, JFK to LHR, JFK to LHR).mapIndexed { i, (a, b) -> fly(a, b, at("2027-01-01T10:00:00Z") + Duration.ofDays(2L * i), 8.0) }
        assertEquals(1.0 to fs[2].id, board(fs)[BadgeFamily.RoundTrip].let { it.value to it.earned.first().flightId })
    }

    @Test fun longLayovers() {
        val first = fly(LHR, CDG, "2027-01-01T08:00:00Z", 1.2)
        val long = fly(CDG, FRA, "2027-01-01T11:40:00Z", 1.2)
        val short = fly(FRA, MAD, "2027-01-01T13:40:00Z", 2.5)
        val other = fly(LHR, JFK, "2027-01-01T20:00:00Z", 8.0)
        assertEquals(148, Traits.layoverMinutes(first, long))
        assertNull(Traits.layoverMinutes(short, other))
        assertEquals(listOf(long.id), board(first, long, short, other)[BadgeFamily.Layover].earned.map { it.flightId })
    }

    @Test fun continentsFromTimeZones() {
        val expected = mapOf(
            "America/Sao_Paulo" to Continent.SouthAmerica, "America/Argentina/Ushuaia" to Continent.SouthAmerica, "America/New_York" to Continent.NorthAmerica, "America/Panama" to Continent.NorthAmerica,
            "Pacific/Auckland" to Continent.Oceania, "Pacific/Galapagos" to Continent.SouthAmerica, "Asia/Nicosia" to Continent.Europe, "Atlantic/Reykjavik" to Continent.Europe,
            "Indian/Mauritius" to Continent.Africa, "Indian/Maldives" to Continent.Asia, "Africa/Nairobi" to Continent.Africa, "UTC" to null,
        )
        for ((tz, c) in expected) assertEquals(tz, c, Continent.of(tz))
    }

    // Saying so, once

    private val history = series(4) { _, d -> fly(CDG, FRA, d, 1.2) }

    @Test fun anOldLogbookIsNotCelebrated() {
        val (show, seen) = Achievements.celebrations(board(history), since = null, seen = emptySet())
        assertTrue(show.isEmpty())
        assertEquals(board(history).earned.map { it.id }.toSet(), seen)
        val imported = series(12) { _, d -> fly(LHR, JFK, d, 8.0, source = FlightSource.Manual) }
        assertTrue(Achievements.celebrations(board(imported), at("2027-05-01T00:00:00Z"), emptySet()).first.isEmpty())
    }

    @Test fun aLandingIsCelebratedOnce() {
        val since = at("2027-02-01T00:00:00Z")
        val (_, seen) = Achievements.celebrations(board(history), null, emptySet())
        val more = history + (1..6).map { fly(FRA, CDG, "2027-03-0${it}T10:00:00Z", 1.2) }
        val (show, after) = Achievements.celebrations(board(more), since, seen)
        assertTrue(show.any { it.id == "flights.2" })
        assertEquals(show.size, show.map { it.family }.toSet().size)
        assertEquals(emptyList<EarnedLevel>() to after, Achievements.celebrations(board(more), since, after))
    }

    @Test fun onlyTheHighestNewLevelShows() {
        val (show, seen) = Achievements.celebrations(board(fly(LHR, SYD, "2027-02-01T10:00:00Z", 22.0)), at("2027-01-01T00:00:00Z"), emptySet())
        assertEquals(listOf(5), show.filter { it.family == BadgeFamily.Longest }.map { it.level })
        assertTrue(seen.containsAll((1..5).map { "longest.$it" }))
    }

    @Test fun samplesAreNeverCelebrated() {
        val b = board(fly(LHR, SYD, "2027-02-01T10:00:00Z", 22.0, source = FlightSource.Sample))
        assertEquals(emptyList<EarnedLevel>() to emptySet<String>(), Achievements.celebrations(b, at("2027-01-01T00:00:00Z"), emptySet()))
    }

    // Search

    private val book = listOf(
        fly(LHR, JFK, "2026-03-01T10:00:00Z", 8.0, late = 40).copy(number = "BA 117", airlineName = "British Airways", seat = "12A"),
        fly(JFK, SFO, "2027-02-01T18:00:00Z", 6.0).copy(number = "UA 5", notes = "Window, wing view"),
        fly(GRU, MAD, "2027-03-01T23:30:00Z", 10.0),
        fly(LHR, NRT, "2027-08-01T10:00:00Z", 14.0).let { f -> f.copy(arrival = f.arrival.copy(actual = null, airport = NRT.copy(city = "Tōkyō"))) },
    )
    private fun search(q: String) = FlightSearch.run(q, book, now)
    private fun found(q: String) = search(q).flights.map { it.id.takeLast(3).toInt() - book[0].id.takeLast(3).toInt() }

    @Test fun findsWhatPeopleAskFor() {
        assertEquals(listOf(3, 2, 1, 0), found(""))
        assertEquals("All flights", search("  ").explanation)
        assertEquals(listOf(2), found("longest past flight"))
        assertEquals(listOf(3), found("longest flight this year"))
        assertEquals(4, found("longest flights").size)
        assertEquals(listOf(3), found("to Tokyo"))
        assertEquals(listOf(0), found("from lhr to jfk"))
        assertEquals(listOf(0), found("delayed last year"))
        assertEquals(listOf(0), found("2026"))
        assertEquals(listOf(3), found("next flight"))
        assertEquals(listOf(1), found("domestic"))
        assertEquals("half past eight in the evening", listOf(2), found("red-eye"))
        assertEquals(listOf(0), found("ba117"))
        assertEquals(listOf(0), found("12a"))
        assertEquals(listOf(1), found("window"))
        assertEquals(emptyList<Int>(), found("to mars"))
        assertEquals("Showing flights longest, in 2027", search("longest flight this year").explanation)
    }

    @Test fun oddQueriesNeverThrow() { for (q in listOf("to", "from", "to to to", "(((", "\\d+", "“”", "from  to", "x".repeat(5_000))) search(q) }
}
