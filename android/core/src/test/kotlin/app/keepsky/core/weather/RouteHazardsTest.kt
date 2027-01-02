package app.keepsky.core.weather

import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.flight.JFK
import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.T0
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import app.keepsky.core.flight.min
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.model.Coord
import app.keepsky.core.weather.HazardReport.Kind
import app.keepsky.core.weather.HazardReport.Severity
import app.keepsky.core.weather.HazardReport.Source
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RouteHazardsTest {
    private val f = flight()
    private val db = AirportDatabase.shared.value
    private fun json(s: String) = Json.parseToJsonElement(s)
    private fun way(share: Double) = GeoMath.interpolate(LHR.coord, JFK.coord, share)
    private fun square(c: Coord, half: Double = 2.0) = listOf(Coord(c.lat - half, c.lon - half), Coord(c.lat - half, c.lon + half), Coord(c.lat + half, c.lon + half), Coord(c.lat + half, c.lon - half))
    private fun report(at: Double = 0.5, source: Source = Source.Warning, severity: Severity = Severity.Severe, low: Double? = 30_000.0, high: Double? = 39_000.0, area: List<Coord> = square(way(at)), from: Instant = T0 - hours(1), to: Instant = T0 + hours(9)) =
        HazardReport(source, Kind.Turbulence, severity, area, low, high, from, to)
    private fun pilot(at: Double = 0.5, severity: Severity = Severity.Moderate, seen: Instant = T0, feet: Double = 36_000.0) = report(at, Source.Pilot, severity, feet, feet, listOf(way(at)), seen, seen)

    @Test fun `an area across the way at the right height and time is met half way`() {
        val met = RouteHazards.meet(listOf(report()), f, T0 - hours(2)).single()
        assertTrue(met.starts.toMinutes() in 180..260)
        assertTrue(met.lasts.toMinutes() in 10..60)
    }

    @Test fun `too low, too late, too far or behind the plane is not met`() {
        val now = T0 - hours(2)
        assertEquals(0, RouteHazards.meet(listOf(report(low = 0.0, high = 10_000.0)), f, now).size)
        assertEquals(0, RouteHazards.meet(listOf(report(from = T0 - hours(9), to = T0 - hours(5))), f, now).size)
        assertEquals(0, RouteHazards.meet(listOf(report(area = square(Coord(10.0, 10.0)))), f, now).size)
        assertEquals(0, RouteHazards.meet(listOf(report(at = 0.3)), f, T0 + hours(6)).size)
    }

    @Test fun `pilots count when they met something real, here and lately`() {
        assertEquals(1, RouteHazards.meet(listOf(pilot()), f, T0 + hours(1)).size)
        assertEquals(0, RouteHazards.meet(listOf(pilot(severity = Severity.Light)), f, T0 + hours(1)).size)
        assertEquals(0, RouteHazards.meet(listOf(pilot(seen = T0 - hours(4))), f, T0).size)
        assertEquals(0, RouteHazards.meet(listOf(pilot(feet = 8_000.0)), f, T0).size)
    }

    @Test fun `two of a kind close together are one line, and it says how many`() {
        val met = RouteHazards.meet(listOf(pilot(0.50), pilot(0.53)), f, T0).single()
        assertEquals(2, met.count)
        assertEquals("2 pilot reports", met.said)
        assertEquals(2, RouteHazards.meet(listOf(pilot(0.3), pilot(0.7)), f, T0).size)
        assertEquals("the same warning in both lists", 1, RouteHazards.meet(listOf(report(), report()), f, T0).single().count)
    }

    @Test fun `an area across the date line holds what is in it`() {
        val area = listOf(Coord(40.0, 175.0), Coord(40.0, -175.0), Coord(50.0, -175.0), Coord(50.0, 175.0))
        assertEquals(0.0, RouteHazards.distance(Coord(45.0, 179.0), area), 0.0)
        assertEquals(0.0, RouteHazards.distance(Coord(45.0, -179.0), area), 0.0)
        assertTrue(RouteHazards.distance(Coord(45.0, 170.0), area) in 350.0..450.0)
    }

    @Test fun `the world's warnings are read`() {
        val all = RouteHazards.warnings(json("""
            [{"isigmetId":1,"hazard":"TURB","qualifier":"SEV","validTimeFrom":1790000000,"validTimeTo":1790014400,"base":30000,"top":39000,
              "coords":[{"lat":40,"lon":-60},{"lat":42,"lon":-60},{"lat":42,"lon":-55},{"lat":40,"lon":-55}]},
             {"hazard":"ICE","qualifier":"MOD","validTimeFrom":1790000000,"validTimeTo":1790014400,"base":null,"top":20000,"coords":[[40,-60],[42,-60],[42,-55]]},
             {"hazard":"DS","coords":[{"lat":1,"lon":1}]}, {"hazard":"TURB","coords":[]}]"""), T0)
        assertEquals(listOf(Kind.Turbulence to Severity.Severe, Kind.Icing to Severity.Moderate), all.map { it.kind to it.severity })
        assertEquals(30_000.0, all[0].base!!, 0.0)
        assertEquals(Instant.ofEpochSecond(1790000000), all[0].from)
        assertNull(all[1].base)
        assertEquals(Coord(40.0, -60.0), all[1].area[0])
    }

    @Test fun `United States warnings leave outlooks out and count as severe`() {
        val r = RouteHazards.warnings(json("""
            [{"airSigmetType":"SIGMET","hazard":"CONVECTIVE","severity":5,"altitudeLow1":null,"altitudeHi1":45000,"validTimeFrom":1790000000,"validTimeTo":1790007200,
              "coords":[{"lat":"35.1","lon":"-100.2"},{"lat":"36","lon":"-99"},{"lat":"35","lon":"-98"}],"rawAirSigmet":"CONVECTIVE SIGMET 12C TOPS TO FL450"},
             {"airSigmetType":"OUTLOOK","hazard":"CONVECTIVE","coords":[{"lat":1,"lon":1},{"lat":2,"lon":2}]}]"""), T0).single()
        assertEquals(Kind.Thunderstorms to Severity.Severe, r.kind to r.severity)
        assertEquals(45_000.0, r.top!!, 0.0)
        assertEquals(Coord(35.1, -100.2), r.area[0])
    }

    @Test fun `US forecasts stand for an hour and a half each way`() {
        val r = RouteHazards.forecasts(json("""
            [{"validTime":"2026-12-20T18:00:00Z","hazard":"TURB-HI","base":"FL240","top":"390","coords":[{"lat":"40.5","lon":"-100.0"},{"lat":"41","lon":"-99"}]},
             {"hazard":"IFR","validTime":"2026-12-20T18:00:00Z","coords":[{"lat":1,"lon":1},{"lat":2,"lon":2}]}]""")).single()
        assertEquals(24_000.0 to 39_000.0, r.base to r.top)
        assertEquals(Instant.parse("2026-12-20T16:30:00Z") to Instant.parse("2026-12-20T19:30:00Z"), r.from to r.to)
    }

    @Test fun `pilots are read from the fields and from their own words`() {
        val all = RouteHazards.pilots(json("""
            [{"obsTime":1790000000,"acType":"B738","lat":39.8,"lon":-104.7,"fltLvl":350,"tbInt1":"MOD","icgInt1":"NEG","rawOb":"UA /OV DEN/TB MOD/IC NEG"},
             {"obsTime":1790000100,"lat":40,"lon":-100,"fltLvl":"DURD","rawOb":"UA /OV ABC/TB MOD-SEV"},
             {"obsTime":1790000100,"lat":41,"lon":-99,"rawOb":"UA /TB NEG/IC LGT RIME"}, {"obsTime":1790000200,"rawOb":"no position"}]"""))
        assertEquals(listOf(Kind.Turbulence to Severity.Moderate, Kind.Turbulence to Severity.Severe, Kind.Icing to Severity.Light), all.map { it.kind to it.severity })
        assertEquals(35_000.0 to "B738", all[0].base to all[0].aircraft)
        assertNull(all[1].base)
    }

    @Test fun `a place is named when one is near`() {
        assertEquals("Delhi", RouteHazards.near(Coord(28.0, 77.0), db.all))
        assertNull(RouteHazards.near(Coord(45.0, -40.0), db.all))
    }

    @Test fun `odd answers give nothing`() {
        assertTrue(RouteHazards.warnings(json("""{"error":"bad"}"""), T0).isEmpty())
        assertTrue(RouteHazards.pilots(json("[1,2]")).isEmpty())
    }

    @Test fun `said in words`() {
        assertEquals("Between 30,000 and 39,000 ft", report().height)
        assertEquals("Up to 39,000 ft", report(low = null).height)
        assertEquals("At 36,000 ft", pilot().height)
        assertEquals("Severe turbulence", report().title)
        val h = HazardAhead(report(), min(70), min(20), way(0.5))
        assertEquals("About 1h 10m after takeoff, for about 20m", h.timing(f, T0 - hours(2)))
        val off = app.keepsky.core.flight.FlightClock.takeoff(f)
        assertEquals("On your route now, for about 20m", h.timing(f, off + min(68)))
        assertEquals("In about 50m, for about 20m", h.timing(f, off + min(20)))
    }

    @Test fun `only the lists that say something about this route are asked, and one that fails is owned up to`() = runBlocking {
        val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val what = request.path!!.substringAfter("data/"); asked += what
                    return when {
                        what.startsWith("isigmet") -> MockResponse().setBody("""[{"hazard":"TURB","validTimeFrom":${T0.epochSecond},"validTimeTo":${T0.epochSecond + 30000},"coords":[${square(way(0.5)).joinToString(",") { "{\"lat\":${it.lat},\"lon\":${it.lon}}" }}]}]""")
                        what.startsWith("pirep") -> MockResponse().setResponseCode(500)
                        else -> MockResponse().setResponseCode(204)
                    }
                }
            }
            val skies = WebSkies(OkHttpClient(), { T0 }) { server.url("/").toString() + it }
            val h = skies.hazards(f)!!
            assertEquals(1, h.ahead.size)
            assertTrue(h.partly && h.pilotsReportHere)
            assertEquals(5, asked.size)
            asked.clear()
            val india = flight(from = db.airport("MAA")!!, to = db.airport("DEL")!!, block = hours(3))
            val quiet = skies.hazards(india)!!
            assertFalse(quiet.pilotsReportHere || quiet.partly)
            assertEquals("the world's list is still fresh", emptyList<String>(), asked)
        }
    }
}
