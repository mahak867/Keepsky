package app.keepsky.core.weather

import app.keepsky.core.flight.Fmt
import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.at
import app.keepsky.core.flight.hours
import app.keepsky.core.store.Clock
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    private val now = at("2026-06-13T05:00:00Z")
    private fun taf(raw: String) = Taf.read(raw, now)!!

    @Test fun `reads what a forecast means for flights`() {
        val t = taf("TAF VIDP 130500Z 1306/1412 27008KT 4000 HZ NSC BECMG 1312/1314 0800 FG PROB40 TEMPO 1318/1322 +TSRA BKN030CB FM140300 30012KT CAVOK")
        fun says(time: String) = t.at(at(time)).let { it.impact to it.phrase }
        assertEquals(Taf.Impact.Minor to "Haze or mist", says("2026-06-13T07:00:00Z"))
        assertEquals("from when the change begins", Taf.Impact.Moderate to "Low visibility", says("2026-06-13T13:00:00Z"))
        assertEquals(Taf.Impact.Severe to "Thunderstorms, 40% chance", says("2026-06-13T19:00:00Z"))
        assertEquals(Taf.Impact.Clear to "No weather delays expected", says("2026-06-14T04:00:00Z"))
        assertEquals("within an hour of the storm", Taf.Impact.Severe, t.around(at("2026-06-13T17:15:00Z"))!!.impact)
        assertNull("beyond its reach", t.around(at("2026-06-14T12:00:00Z")))
        val w = t.windows(now, now + hours(48))
        assertEquals(at("2026-06-13T06:00:00Z") to at("2026-06-14T12:00:00Z"), w.first().start to w.last().end)
        assertTrue("no gaps", w.zipWithNext().all { (a, b) -> a.end == b.start && a.assessment != b.assessment })
    }

    @Test fun `reads miles, metres and every way to write them`() {
        fun first(words: String) = taf("TAF KJFK 130520Z 1306/1412 $words").at(at("2026-06-13T08:00:00Z")).phrase
        assertEquals("Dense fog", first("VRB03KT 1/4SM FG VV002"))
        assertEquals("Haze or mist", first("18005KT 1 1/2SM BR"))
        assertEquals("Haze or mist", first("18005KT 11/2SM BR"))
        assertEquals("No weather delays expected", first("18005KT P6SM SCT008"))
        assertEquals("Strong wind", first("24015MPS 9999"))
        assertEquals("Snow or ice (de-icing)", first("18005KT P6SM -FZDZ"))
        assertEquals("Low cloud", first("18005KT P6SM OVC003"))
        assertEquals("nearby, not overhead", Taf.Impact.Moderate, taf("TAF KJFK 1306/1412 VCTS").at(at("2026-06-13T08:00:00Z")).impact)
    }

    @Test fun `a forecast over the end of a month is placed right, and nonsense is refused`() {
        val t = Taf.read("TAF EGLL 312300Z 0100/0206 24008KT 9999", at("2026-08-31T23:30:00Z"))!!
        assertEquals(at("2026-09-01T00:00:00Z") to at("2026-09-02T06:00:00Z"), t.from to t.to)
        for (bad in listOf("", "TAF EGLL NIL", "TAF EGLL 130500Z NIL=", "hello", "9999/9999")) assertNull(bad, Taf.read(bad, now))
    }

    @Test fun `reads a station's report`() {
        val w = WebSkies.read(Json.parseToJsonElement("""[{"rawOb":"METAR EGLL","fltCat":"IFR","temp":11.6,"wspd":18,"wgst":34,"wxString":"-TSRA","obsTime":1781327400,"rawTaf":"TAF EGLL"}]"""))!!
        assertEquals("Low cloud or poor visibility · " + Fmt.temperature(11.6), w.line)
        assertEquals(listOf("Thunderstorms", "Gusts to 34 kt", "Low cloud or poor visibility"), w.concerns)
        assertEquals(0.7, w.severity, 0.001)
        assertNull(WebSkies.read(Json.parseToJsonElement("[]")))
        assertEquals("54°F" to "12°C", Fmt.temperature(12.0, "US") to Fmt.temperature(11.6, "IN"))
    }

    @Test fun `reads the FAA's list`() {
        val xml = """<?xml version="1.0"?><!DOCTYPE AIRPORT_STATUS_INFORMATION SYSTEM "http://www.fly.faa.gov/AirportStatus.dtd"><AIRPORT_STATUS_INFORMATION><Update_Time>Thu Jan 1 05:00:00 2026 GMT</Update_Time>
            <Delay_type><Name>Ground Stop Programs</Name><Ground_Stop_List><Program><ARPT>JFK</ARPT><Reason>THUNDERSTORMS</Reason><End_Time>2:30 pm EDT.</End_Time></Program></Ground_Stop_List></Delay_type>
            <Delay_type><Name>Ground Delay Programs</Name><Ground_Delay_List><Ground_Delay><ARPT>SFO</ARPT><Reason>low ceilings</Reason><Avg>1 hour and 5 minutes</Avg><Max>2 hours</Max></Ground_Delay></Ground_Delay_List></Delay_type>
            <Delay_type><Name>General Arrival/Departure Delay Info</Name><Arrival_Departure_Delay_List><Delay><ARPT>EWR</ARPT><Reason>VOL</Reason><Arrival_Departure Type="Departure"><Min>16 minutes</Min><Max>30 minutes</Max><Trend>Increasing</Trend></Arrival_Departure></Delay></Arrival_Departure_Delay_List></Delay_type>
            </AIRPORT_STATUS_INFORMATION>"""
        val all = FaaProgram.read(xml)!!
        assertEquals(listOf("Ground stop. Reason: thunderstorms", "Ground delay program, averaging 1h 05m. Reason: low ceilings", "Departure delays, averaging 30m. Reason: vol"), all.map { it.plain })
        assertEquals(listOf("JFK", "SFO", "EWR"), all.map { it.airport })
        assertNull("unreadable isn't none", FaaProgram.read("<html>"))
    }

    @Test fun `shows the hours around landing`() {
        val start = at("2026-06-13T00:00:00Z").epochSecond
        val json = """{"hourly":{"time":[${(0..47).joinToString { "${start + it * 3600}" }}],"temperature_2m":[${(0..47).joinToString { if (it == 3) "null" else "$it.4" }}],"weather_code":[${(0..47).joinToString { "61" }}],"precipitation_probability":[${(0..47).joinToString { "40" }}]}}"""
        val hours = HourWeather.read(Json.parseToJsonElement(json))
        assertEquals("an hour without a temperature is left out", 47, hours.size)
        val six = HourWeather.around(hours, at("2026-06-13T10:20:00Z"))
        assertEquals(listOf(9.4, 10.4, 11.4, 12.4, 13.4, 14.4), six.map { it.tempC })
        assertEquals("Rain", six[1].words)
        assertTrue(HourWeather.around(hours, at("2026-06-15T10:00:00Z")).isEmpty())
    }

    @Test fun `asks once for a while, and says nothing when nobody answers`(): Unit = runBlocking {
        MockWebServer().use { server ->
            var time = now
            val heathrow = LHR.copy(icao = "EGLL")
            val skies = WebSkies(OkHttpClient(), Clock { time }) { server.url("/").toString() + it }
            server.enqueue(MockResponse().setBody("""[{"rawOb":"METAR EGLL","temp":9}]"""))
            assertEquals(9.0, skies.weather(heathrow)!!.tempC!!, 0.0)
            assertEquals(9.0, skies.weather(heathrow)!!.tempC!!, 0.0)
            assertEquals("/aviationweather.gov/api/data/metar?ids=EGLL&format=json&taf=true", server.takeRequest().path)
            time += hours(1)
            server.enqueue(MockResponse().setResponseCode(500))
            assertNull(skies.weather(heathrow))
            assertEquals(2, server.requestCount)
            assertTrue("too far ahead to ask", skies.landing(LHR, time + hours(24 * 20)).isEmpty())
            assertEquals(2, server.requestCount)
        }
    }
}
