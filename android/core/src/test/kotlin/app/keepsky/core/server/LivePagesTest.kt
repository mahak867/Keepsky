package app.keepsky.core.server

import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.JFK
import app.keepsky.core.flight.Fmt
import app.keepsky.core.flight.T0
import app.keepsky.core.flight.arrival
import app.keepsky.core.flight.departure
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import app.keepsky.core.flight.min
import app.keepsky.core.flight.reported
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.model.LivePosition
import app.keepsky.core.store.Clock
import app.keepsky.core.store.MemorySecretStore
import app.keepsky.core.store.SecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LivePagesTest {
    private var now = T0 - hours(3)
    private val server = FakeKeepskyServer { now.epochSecond }
    private val secrets = MemorySecretStore()
    private fun store(on: String? = server.url, kept: SecretStore = secrets) = LivePagesStore(CoroutineScope(Dispatchers.Unconfined), kept, Clock { now }, { false }, Dispatchers.Unconfined) { HttpKeepskyServer(it, OkHttpClient()) }.apply { connect(on) }

    private val mine = flight(gate = "B32").copy(seat = "42K", cabin = "Economy", bookingCode = "QX7PZB", notes = "Meet Priya at arrivals", friendName = "Sam Rivera", lastUpdated = T0 - hours(4))

    @After fun stop() = server.close()

    private fun page(store: LivePagesStore, f: Flight = mine) = store.state.value.page(f.id, now)
    /** What someone with the link reads. */
    private fun read(page: LivePage): JsonObject {
        val plain = Sealing.open(server.pages.getValue(page.id).blob, Sealing.webBytes(page.link.substringAfter('#'))!!, LivePage.bound(page.id))!!
        return KeepskyJson.parseToJsonElement(plain.toString(Charsets.UTF_8)) as JsonObject
    }

    // The format shared with the iPhone (LiveShareTests.swift) and the page's script (backend/test/share.test.ts).

    @Test fun `seals the same bytes as the iPhone and the page`() {
        val key = ByteArray(32) { it.toByte() }
        val nonce = ByteArray(12) { (0xa0 + it).toByte() }
        val id = "AAECAwQFBgcICQoLDA0ODw"
        val blob = "oKGio6SlpqeoqaqrnToKD3/6Lp0MEOqxYgji5FL5GDCqg3NO4dJW+qWY2f5ImuAB/hGjmX0="
        assertEquals(blob, Sealing.seal("""{"v":1,"number":"UA 841"}""".toByteArray(), key, LivePage.bound(id), nonce))
        assertEquals("""{"v":1,"number":"UA 841"}""", Sealing.open(blob, key, LivePage.bound(id))?.toString(Charsets.UTF_8))
        assertNull(Sealing.open(blob, key, LivePage.bound("BBECAwQFBgcICQoLDA0ODw")))
        assertNull(Sealing.open(blob, ByteArray(32), LivePage.bound(id)))
        assertNull(Sealing.open("not base64", key, LivePage.bound(id)))
        assertEquals("https://x.example.dev/s/$id#AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8", LivePage("f", id, Sealing.webText(key), "", "https://x.example.dev", now).link)
    }

    @Test fun `new pages are random and well formed`() {
        val a = LivePage.make(mine, "https://x.example.dev")
        val b = LivePage.make(mine, "https://x.example.dev")
        assertTrue(Regex("[A-Za-z0-9_-]{22}").matches(a.id))
        assertEquals(43, a.key.length)
        assertTrue(Regex("[0-9a-f]{64}").matches(a.token))
        assertNotEquals(a.id, b.id); assertNotEquals(a.key, b.key); assertNotEquals(a.token, b.token)
        assertEquals("x.example.dev/s/…", a.shortLink)
    }

    @Test fun `the summary holds nothing personal`() {
        val text = KeepskyJson.encodeToString(LiveSummary.serializer(), LiveSummary.of(mine, now, false))
        for (secret in listOf("42K", "Economy", "QX7PZB", "Priya", "Sam Rivera", "seat", "booking", "notes")) assertFalse(secret, secret in text)
        assertEquals(setOf("v", "number", "airline", "airlineCode", "status", "dep", "arr", "updated", "ldg", "units"), (KeepskyJson.parseToJsonElement(text) as JsonObject).keys)
    }

    @Test fun `the summary carries the flight as the page reads it`() {
        val s = LiveSummary.of(mine.departure { copy(terminal = " 5 ", revised = T0 + min(25)) }, now, true)
        assertEquals("checkIn", s.status)
        assertEquals(T0.toEpochMilli(), s.dep.sched)
        assertEquals((T0 + min(25)).toEpochMilli(), s.dep.est)
        assertNull(s.dep.act)
        assertEquals("5", s.dep.terminal); assertEquals("B32", s.dep.gate); assertEquals(25, s.dep.delay)
        assertEquals(51.47, s.dep.lat!!, 0.0); assertEquals(-73.779, s.arr.lon!!, 0.0)
        assertEquals((T0 - hours(4)).toEpochMilli(), s.updated)
        assertEquals("mi", s.units)
        assertNull(LiveSummary.of(mine.copy(phase = FlightPhase.Cancelled), now, false).ldg)
    }

    @Test fun `the position and a landing estimate only while it flies and the report is recent`() {
        val later = T0 + hours(3)
        val f = mine.departure { copy(actual = T0) }.arrival { copy(baggageBelt = "7") }.reported(FlightPhase.EnRoute)
            .copy(lastUpdated = later, position = LivePosition(52.12345, -30.98765, 35_000.0, 480.0, 290.0, reportedAt = later - min(2), source = "test"))
        val s = LiveSummary.of(f, later, false)
        assertEquals(52.123, s.pos!!.lat, 0.0)
        assertEquals("7", s.arr.belt)
        val km = s.eta!!.km
        val expected = (later - min(2)).toEpochMilli() + ((km / (480 * 1.852) * 3600 + 600) * 1000).toLong()
        assertEquals(expected.toDouble(), s.eta!!.at.toDouble(), 3_000.0)
        val old = LiveSummary.of(f, later + min(40), false)
        assertNull(old.pos); assertNull(old.eta)
        assertEquals(listOf("Status", "Departure", "Arrival", "Landing estimate", "Map"), LivePreview.of(s).rows.map { it.label })
    }

    @Test fun `the preview says what the page shows`() {
        Fmt.clock24 = true
        val rows = LivePreview.of(LiveSummary.of(mine.departure { copy(terminal = "5", revised = T0 + min(25)) }, now, false)).rows
        assertEquals("Check-in open · 25m late", rows[0].value)
        assertEquals("LHR · 11:25", rows[1].value)
        assertEquals(listOf("Terminal 5", "Gate B32"), rows[1].details)
        assertEquals("The planned route", rows.last().value)
        val nowhere = mine.copy(arrival = mine.arrival.copy(airport = JFK.copy(lat = 0.0, lon = 0.0)))
        assertEquals("No map: an airport's location is unknown", LivePreview.of(LiveSummary.of(nowhere, now, false)).rows.last().value)
        val diverted = mine.copy(phase = FlightPhase.Diverted, divertedTo = LHR)
        assertEquals("Diverted to LHR", LivePreview.of(LiveSummary.of(diverted, now, false)).rows[0].value)
    }

    // Making, changing and ending one

    @Test fun `makes a page that the link opens, and keeps it`() = runBlocking {
        val pages = store()
        assertNull(pages.start(mine))
        val page = page(pages)!!
        assertEquals("\"BA 117\"", read(page)["number"].toString())
        assertEquals(LivePage.endOf(mine), page.endsAt)
        assertFalse("the key never reaches the server", server.asked.any { page.key in it })
        // The same one again, and after a restart.
        assertNull(pages.start(mine))
        assertEquals(1, server.pages.size)
        assertEquals(page, page(store()))
    }

    @Test fun `sends a flight again only when it changed`() = runBlocking {
        val pages = store()
        pages.start(mine)
        pages.syncAll(listOf(mine))
        pages.syncAll(listOf(mine.copy(seat = "1A", notes = "x")))
        assertEquals(1, server.asked.count { it.startsWith("PUT") })
        pages.syncAll(listOf(mine.departure { copy(gate = "C3") }))
        assertEquals(2, server.asked.count { it.startsWith("PUT") })
        assertTrue("C3" in read(page(pages)!!).toString())
        assertNull(pages.send(mine))
        assertEquals(3, server.asked.count { it.startsWith("PUT") })
    }

    @Test fun `stopping ends it on the server, and deleting the flight does too`() = runBlocking {
        val pages = store()
        pages.start(mine)
        assertNull(pages.stop(mine.id))
        assertTrue(server.pages.isEmpty())
        assertNull(page(pages))
        pages.start(mine)
        pages.syncAll(emptyList())
        assertTrue(server.pages.isEmpty() && pages.state.value.pages.isEmpty())
        assertNull(secrets.read("live_pages"))
    }

    @Test fun `a page that can't be ended now stays in the list`() = runBlocking {
        val pages = store()
        pages.start(mine)
        server.refuses = 429 to "rate_limited"
        assertEquals("The server is busy. Try again in a minute.", pages.stop(mine.id))
        assertNotNull(page(pages))
        server.refuses = null
        assertNull(pages.stop(mine.id))
    }

    @Test fun `the page ends six hours after landing, and a late flight moves that`() = runBlocking {
        val pages = store()
        pages.start(mine)
        val late = mine.arrival { copy(revised = scheduled + hours(2)) }
        pages.syncAll(listOf(late))
        assertEquals(late.arrival.best + hours(6), page(pages)!!.endsAt)
        now = late.arrival.best + hours(6)
        assertNull(page(pages))
        pages.syncAll(listOf(late))
        assertTrue(pages.state.value.pages.isEmpty())
    }

    @Test fun `a page that belongs to someone else by now is dropped`() = runBlocking {
        val pages = store()
        pages.start(mine)
        server.refuses = 403 to "not_owner"
        pages.syncAll(listOf(mine.departure { copy(gate = "C3") }))
        assertTrue(pages.state.value.pages.isEmpty())
    }

    @Test fun `says why there can't be one`() = runBlocking {
        val pages = store()
        assertEquals("Sample trips are made up, so they can't have a live page.", pages.start(mine.copy(source = FlightSource.Sample)))
        now = LivePage.endOf(mine)
        assertEquals("This flight landed more than 6 hours ago, so its live page has ended.", pages.start(mine))
        now = mine.arrival.best - java.time.Duration.ofDays(31)
        assertEquals("You can make a live page up to 30 days before the flight lands.", pages.start(mine))
        assertTrue(server.asked.isEmpty())
        now = T0
        server.isOld = true
        assertEquals("This server can't make live pages yet. It needs an update.", pages.start(mine))
        server.isOld = false
        assertFalse(store(on = null).state.value.available)
        assertEquals("Live pages need a Keepsky server.", store(on = null).start(mine))
        server.close()
        assertEquals("Couldn't reach the server.", pages.start(mine))
    }

    @Test fun `tokens that can't be opened right now are never written over`() = runBlocking {
        store().start(mine)
        val shut = object : SecretStore by secrets { override fun read(name: String): String? = null }
        assertEquals("This phone can't open its saved keys right now. Try again in a moment.", store(kept = shut).start(mine.copy(id = "f2")))
        assertNotNull(page(store()))
    }

    init { Locale.setDefault(Locale.UK) }
}
