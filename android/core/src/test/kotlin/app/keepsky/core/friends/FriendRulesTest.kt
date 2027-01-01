package app.keepsky.core.friends

import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.flight.DEL
import app.keepsky.core.flight.JFK
import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.airport
import app.keepsky.core.flight.at
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import app.keepsky.core.model.KeepskyJson
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.util.Locale

/** What leaves the phone when two friends compare. The cases are the iPhone's (KeepskyTests/FriendsTests.swift). */
class FriendRulesTest {
    private val maa = airport("MAA", 12.99, 80.17, "Asia/Kolkata", country = "India")
    private val sin = airport("SIN", 1.36, 103.99, "Asia/Singapore", country = "Singapore")
    private val kul = airport("KUL", 2.75, 101.71, "Asia/Kuala_Lumpur", country = "Malaysia")
    private val lost = airport("ZZZ", 0.0, 0.0, "UTC")
    private val now = at("2026-12-26T06:00:00Z")

    private fun flown(from: Airport, to: Airport, leaves: String, source: FlightSource = FlightSource.Manual) =
        flight(from = from, to = to, departs = at(leaves), block = hours(4), source = source, id = "$leaves $source")

    private fun card(vararg flights: Flight) = FriendRules.card(flights.toList(), now, ZoneOffset.UTC)

    @Test fun `counts only your own landed flights`() {
        val card = card(
            flown(maa, sin, "2026-02-01T00:00:00Z"), flown(maa, sin, "2026-03-02T00:00:00Z").copy(phase = FlightPhase.Cancelled),
            flown(maa, sin, "2026-03-03T00:00:00Z", FlightSource.Sample), flown(maa, sin, "2026-12-27T00:00:00Z"),
        )
        assertEquals(1, card.all.flights)
        assertEquals(2, card.all.airports)
        assertEquals(listOf("India", "Singapore"), card.countries)
        assertEquals(card.countries.size, card.all.countries)
        assertEquals(GeoMath.distanceKm(maa.coord, sin.coord), card.all.km.toDouble(), 1.0)
        assertEquals(card.all.km, card.all.longestKm)
        // Takeoff to landing, like the logbook, so a little under the four hours from gate to gate.
        assertTrue(card.all.hours in 3..4)
    }

    /** 1 January 01:00 in Chennai is still 31 December in UTC: the year is the one on the calendar where it left. */
    @Test fun `the year is the one where the flight left`() {
        val newYear = flown(maa, sin, "2025-12-31T19:30:00Z")
        val card = card(newYear, flown(maa, sin, "2025-06-01T00:00:00Z"))
        assertEquals(2, card.all.flights)
        assertEquals(CompareCard.Year(2026, card(newYear).all), card.year)
    }

    @Test fun `a diverted flight counts to where it went`() =
        assertEquals(listOf("India", "Malaysia"), card(flown(maa, sin, "2026-02-01T00:00:00Z").copy(divertedTo = kul)).countries)

    @Test fun `an unknown place adds no distance and no country`() {
        val card = card(flown(maa, lost, "2026-02-01T00:00:00Z"))
        assertEquals(0, card.all.km)
        assertEquals(listOf("India"), card.countries)
    }

    @Test fun `made-up trips count only among made-up friends`() {
        val flights = listOf(flown(maa, sin, "2026-02-01T00:00:00Z"), flown(LHR, JFK, "2026-03-01T00:00:00Z", FlightSource.Sample))
        assertEquals(listOf("United Kingdom", "United States"), FriendRules.card(flights, now, ZoneOffset.UTC, samples = true).countries)
    }

    /** Only totals and country names: no flight number, date, airport, seat, booking code or note. */
    @Test fun `the card holds nothing about a flight`() {
        val f = flown(LHR, DEL, "2026-02-01T00:00:00Z").copy(seat = "14A", bookingCode = "SECRET", notes = "with Sam")
        val text = KeepskyJson.encodeToString(card(f))
        val json = KeepskyJson.parseToJsonElement(text).jsonObject
        val keys = setOf("flights", "km", "hours", "countries", "airports", "longestKm")
        assertEquals(setOf("all", "year", "countries"), json.keys)
        assertEquals(keys, json.getValue("all").jsonObject.keys)
        assertEquals(keys + "year", json.getValue("year").jsonObject.keys)
        for (secret in listOf("14A", "SECRET", "Sam", "LHR", "DEL", "BA 117", "Test Air", "2026-02")) assertTrue(secret, secret !in text)
    }

    /** cleanCard in backend/src/friends.ts refuses a card with a name it doesn't take, so every country here has to pass. */
    @Test fun `the server takes every country name the airports have`() {
        val taken = Regex("[\\p{L}\\p{M}][\\p{L}\\p{M} .,'’()&-]{1,59}")
        val names = AirportDatabase.shared.value.all.map { it.country }.filter { it.isNotEmpty() }.toSet() +
            Locale.getISOCountries().map { Locale("", it).getDisplayCountry(Locale.ENGLISH) }
        assertTrue(names.size > 100)
        assertEquals(emptyList<String>(), names.filterNot(taken::matches))
    }

    @Test fun `reads a code or a whole link`() {
        for (raw in listOf("HR7M-2QXK", " hr7m 2qxk ", "https://keepsky.mahakf.xyz/f/HR7M2QXK", "keepsky.mahakf.xyz/f/HR7M-2QXK?x=1", "HR7M\u20132QXK", "Try https://keepsky.mahakf.xyz/F/hr7m2qxk now")) {
            assertEquals(raw, "HR7M2QXK", FriendRules.readCode(raw))
        }
        for (raw in listOf("", "HR7M-2QX", "HR7M-2QXO", "https://keepsky.mahakf.xyz/f/", "../me")) assertNull(raw, FriendRules.readCode(raw))
        assertEquals("H, R, 7, M, 2, Q, X, K", FriendRules.spoken("HR7M-2QXK"))
    }

    @Test fun `words for names and distances`() {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            assertEquals("Priya", FriendRules.firstName("  Priya S"))
            assertEquals("less than a tenth of the way round Earth", FriendRules.laps(3_000))
            assertEquals("2.1 times around Earth", FriendRules.laps(84_210))
            assertEquals("1 flight, 3 countries", FriendRules.flights(1) + ", " + FriendRules.countries(3))
        } finally {
            Locale.setDefault(before)
        }
    }
}
