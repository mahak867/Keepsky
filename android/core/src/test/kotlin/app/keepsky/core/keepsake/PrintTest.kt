package app.keepsky.core.keepsake

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.JFK
import app.keepsky.core.flight.airport
import app.keepsky.core.flight.at
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.geo.distanceKm
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import kotlin.math.abs

private val SFO = airport("SFO", 37.6213, -122.3790, "America/Los_Angeles", country = "United States")
private val LAX = airport("LAX", 33.9416, -118.4085, "America/Los_Angeles", country = "United States")
private val SIN = airport("SIN", 1.3644, 103.9915, "Asia/Singapore", country = "Singapore")
private val SYD = airport("SYD", -33.9399, 151.1753, "Australia/Sydney", country = "Australia")
private val ANC = airport("ANC", 61.1743, -149.9963, "America/Anchorage", country = "United States")
private val ICN = airport("ICN", 37.4602, 126.4407, "Asia/Seoul", country = "South Korea")
private val OSL = airport("OSL", 60.1939, 11.1004, "Europe/Oslo", country = "Norway")
private val YHZ = airport("YHZ", 44.8808, -63.5086, "America/Halifax", country = "Canada")

private fun mins(n: Int) = Duration.ofMinutes(n.toLong())

/** A finished flight that took the usual time. */
private fun flight(a: Airport, b: Airport, departs: String, delay: Int = 0, early: Int = 0, id: String = "$a$departs"): Flight {
    val out = at(departs)
    val into = out + mins(GeoMath.typicalBlockMinutes(GeoMath.distanceKm(a.coord, b.coord)))
    return Flight(id = id, number = "CT 1", airlineName = "Test", airlineIata = "CT", source = FlightSource.Live,
        departure = Endpoint(a, out, actual = out + mins(delay)), arrival = Endpoint(b, into, actual = into + mins(delay - early)))
}

private fun traits(f: Flight, history: List<Flight>? = null) = Print.of(f).let { PrintTraits.of(f, it.samples, it.path, history) }

class PrintTest {
    @Test fun `the same flight gives the same print, another one its own`() {
        val f = flight(LHR, JFK, "2026-06-20T18:00:00Z", delay = 75)
        assertEquals(Print.of(f, listOf(f)), Print.of(f, listOf(f)))
        assertEquals(4, Print.of(f).sealCode.length)
        assertNotEquals(Print.seed(f), Print.seed(f.copy(id = "other")))
        assertNotEquals(Print.of(f).sealCode, Print.of(f.copy(id = "other")).sealCode)
    }

    @Test fun `the random numbers are SplitMix64's`() {
        // The first two for the seed 1234567, from the reference code.
        val r = PrintRandom(1234567uL)
        assertEquals(6457827717110365317uL, r.next())
        assertEquals(3203168211198807973uL, r.next())
    }

    @Test fun `samples run from takeoff to landing`() {
        val f = flight(LHR, JFK, "2026-06-20T18:00:00Z")
        val s = Print.of(f).samples
        assertEquals(24, s.size)
        assertEquals(FlightClock.takeoff(f), s.first().time)
        assertEquals(FlightClock.landing(f), s.last().time)
        assertTrue(s.zipWithNext().all { (a, b) -> a.time < b.time })
        assertEquals(LHR.lat, s.first().place.lat, 0.01)
        assertEquals(JFK.lon, s.last().place.lon, 0.01)
    }

    // What it earned

    @Test fun `London to New York on a summer evening is a sunset flight`() {
        val t = traits(flight(LHR, JFK, "2026-06-20T18:00:00Z"))
        assertTrue(PrintTrait.Sunset in t)
        assertFalse(PrintTrait.Sunrise in t || PrintTrait.RedEye in t)
    }

    @Test fun `New York to London overnight is a red-eye with a sunrise`() {
        val t = traits(flight(JFK, LHR, "2026-12-11T03:00:00Z"))
        assertTrue(PrintTrait.RedEye in t && PrintTrait.Sunrise in t)
        assertFalse(PrintTrait.Sunset in t || PrintTrait.ChasingSun in t)
    }

    @Test fun `a red-eye leaves late and flies over four hours`() {
        assertFalse(PrintTraits.isRedEye(flight(JFK, LHR, "2026-12-11T15:00:00Z")))
        assertFalse(PrintTraits.isRedEye(flight(SFO, LAX, "2026-12-11T06:30:00Z")))
    }

    @Test fun `San Francisco to Singapore crosses the date line but not the equator`() {
        val t = traits(flight(SFO, SIN, "2026-03-01T06:00:00Z"))
        assertTrue(PrintTrait.DateLine in t && PrintTrait.UltraLongHaul in t)
        assertFalse(PrintTrait.Equator in t || PrintTrait.LongHaul in t)
    }

    @Test fun `Singapore to Sydney crosses the equator`() {
        val t = traits(flight(SIN, SYD, "2026-12-15T00:00:00Z"))
        assertTrue(PrintTrait.Equator in t && PrintTrait.LongHaul in t)
        assertFalse(PrintTrait.DateLine in t)
    }

    @Test fun `polar only past the polar circle, and then it comes first`() {
        assertFalse(PrintTraits.isPolar(Print.of(flight(ANC, ICN, "2026-03-01T06:00:00Z")).samples))
        assertEquals(PrintTrait.Polar, Print.of(flight(ANC, OSL, "2026-03-01T06:00:00Z")).traits.first())
    }

    @Test fun `ahead of schedule, and chasing the sun`() {
        assertTrue(PrintTrait.Early in traits(flight(LHR, JFK, "2026-06-20T18:00:00Z", early = 12)))
        assertFalse(PrintTrait.Early in traits(flight(LHR, JFK, "2026-06-20T18:00:00Z", early = 5)))
        assertTrue(PrintTrait.ChasingSun in traits(flight(LHR, JFK, "2026-12-10T15:00:00Z")))
        assertFalse(PrintTrait.ChasingSun in traits(flight(LHR, JFK, "2026-12-10T23:00:00Z")))
    }

    @Test fun `new places come from your earlier flights`() {
        val first = flight(LHR, JFK, "2026-01-10T10:00:00Z")
        val back = flight(JFK, LHR, "2026-01-20T10:00:00Z")
        val away = flight(LHR, SIN, "2026-02-10T10:00:00Z")
        val all = listOf(first, back, away)
        assertFalse(traits(back, all).any { it == PrintTrait.NewAirport || it == PrintTrait.NewCountry })
        assertTrue(traits(away, all).containsAll(listOf(PrintTrait.NewAirport, PrintTrait.NewCountry)))
        assertTrue(PrintTrait.NewAirport in traits(first, all))
        assertFalse("nothing is said without a logbook", PrintTrait.NewAirport in traits(away))
    }

    @Test fun `at most three traits, rarest first`() {
        val f = flight(ANC, OSL, "2026-03-01T06:00:00Z", delay = 120)
        val all = traits(f, listOf(f))
        assertTrue(all.size > 3)
        assertEquals(all.sorted(), all)
        assertEquals(all.take(3), Print.of(f, listOf(f)).traits)
    }

    // The shape

    @Test fun `one loop per half hour late, four at most`() {
        assertEquals(listOf(0, 0, 1, 3, 4), listOf(-20, 29, 30, 95, 600).map { Print.loops(it).size })
        assertTrue(Print.loops(600).all { it in 0.0..1.0 })
        assertTrue(PrintTrait.Holding in traits(flight(LHR, JFK, "2026-06-20T18:00:00Z", delay = 200)))
        assertFalse(PrintTrait.Holding in traits(flight(LHR, JFK, "2026-06-20T18:00:00Z", delay = 59)))
    }

    @Test fun `a diverted flight ends where it landed`() {
        val p = Print.of(flight(LHR, JFK, "2026-06-20T18:00:00Z").copy(phase = FlightPhase.Diverted, phaseIsReported = true, divertedTo = YHZ))
        assertEquals(YHZ.lat, p.path.last().lat, 1e-6)
        assertEquals(YHZ.lat, p.samples.last().place.lat, 0.01)
        assertEquals("YHZ", p.toCode)
        assertTrue(p.diverted && PrintTrait.Diverted in p.traits)
        assertNotEquals(Print.SEGMENTS + 1, p.path.size)
        assertEquals(p.path.size, p.points.size)
        assertEquals(p.path.size, p.shares.size)
    }

    @Test fun `it fits the square, departure left, bow up`() {
        for ((a, b) in listOf(LHR to JFK, JFK to LHR, SFO to SIN, SIN to SYD, ANC to OSL)) {
            val points = Print.project(GeoMath.greatCircle(a.coord, b.coord))
            assertEquals(97, points.size)
            assertTrue(points.all { it.x in -1e-9..1 + 1e-9 && it.y in -1e-9..1 + 1e-9 })
            assertTrue(points.first().x < points.last().x)
            assertTrue("${a.code}-${b.code} bows down", points[48].y <= (points.first().y + points.last().y) / 2 + 1e-9)
        }
        val same = Print.project(List(3) { LHR.coord })
        assertTrue(same.first().x < same.last().x)
    }

    @Test fun `a year's paths share one projection`() {
        val o = Print.overlay(listOf(GeoMath.greatCircle(LHR.coord, JFK.coord), GeoMath.greatCircle(SIN.coord, SYD.coord, 10)))
        assertEquals(listOf(97, 11), o.map { it.size })
        assertTrue(o.flatten().all { it.x in -1e-9..1 + 1e-9 && it.y in -1e-9..1 + 1e-9 })
        assertTrue(Print.overlay(emptyList()).isEmpty())
    }

    // The sky

    @Test fun `sky bands, and marks that can be read on them`() {
        assertEquals(
            listOf(PrintSky.Night, PrintSky.Night, PrintSky.Twilight, PrintSky.Golden, PrintSky.Golden, PrintSky.Day),
            listOf(-40.0, -12.1, -5.0, -0.5, 5.9, 30.0).map(PrintSky::of),
        )
        for (sky in PrintSky.entries) assertTrue("$sky", PrintSky.contrast(sky.ink, sky.color) >= 4.5)
        assertTrue(PrintSky.contrast(PrintSky.WHITE, PrintSky.MAT) >= 4.5)
    }

    @Test fun `stars only over the night part`() {
        val p = Print.of(flight(SFO, SIN, "2026-03-01T06:00:00Z"))
        assertTrue(p.stars.isNotEmpty())
        for (s in p.stars) assertEquals(PrintSky.Night, p.samples[minOf(23, (s.x * 24).toInt())].sky)
        assertTrue(Print.of(flight(SIN, SYD, "2026-12-15T00:00:00Z")).stars.isEmpty())
    }

    // The collection

    @Test fun `only finished flights get a print`() {
        val now = at("2026-12-15T12:00:00Z")
        val done = flight(LHR, JFK, "2026-12-15T03:00:00Z")
        fun landing(ago: Int) = done.copy(departure = done.departure.copy(actual = null), arrival = Endpoint(JFK, now + mins(1), runway = now - mins(ago)))
        assertEquals(FlightPhase.Landed, FlightClock.phase(landing(10), now))
        assertFalse(Print.isReady(landing(10), now))
        assertTrue(Print.isReady(landing(16), now))
        assertTrue(Print.isReady(flight(LHR, JFK, "2026-12-01T10:00:00Z"), now))
        assertFalse(Print.isReady(flight(LHR, JFK, "2026-12-01T10:00:00Z").copy(phase = FlightPhase.Cancelled), now))
        val later = flight(LHR, JFK, "2026-12-20T10:00:00Z")
        assertFalse(Print.isReady(later.copy(departure = Endpoint(LHR, later.departure.scheduled), arrival = Endpoint(JFK, later.arrival.scheduled)), now))
    }

    @Test fun `the seal is your place in the logbook`() {
        val a = flight(LHR, JFK, "2026-01-10T10:00:00Z")
        val b = flight(JFK, LHR, "2026-01-20T10:00:00Z")
        val all = listOf(b, flight(LHR, SIN, "2026-01-16T10:00:00Z").copy(phase = FlightPhase.Cancelled), a)
        assertEquals(listOf(1, 2), listOf(a, b).map { Print.sealNumber(it, all) })
        assertEquals("0042", Print.sealLabel(42))
    }

    @Test fun `newest first, and samples only until a flight of your own is done`() {
        val now = at("2026-12-15T12:00:00Z")
        val a = flight(LHR, JFK, "2026-06-20T18:00:00Z")
        val b = flight(SFO, SIN, "2026-03-01T06:00:00Z")
        val sample = flight(SIN, SYD, "2026-07-01T00:00:00Z").copy(source = FlightSource.Sample)
        val prints = Print.all(listOf(b, sample, a), now)
        assertEquals(listOf("LHR", "SFO"), prints.map { it.fromCode })
        assertEquals(listOf(2, 1), prints.map { it.sealNumber })
        assertTrue(PrintTrait.DateLine in Print.traits(prints))
        assertFalse(PrintTrait.Polar in Print.traits(prints))
        assertEquals(listOf(true), Print.all(listOf(sample), now).map { it.sample })
        assertTrue(abs(prints[0].distanceKm - a.distanceKm) < 1)
    }
}
