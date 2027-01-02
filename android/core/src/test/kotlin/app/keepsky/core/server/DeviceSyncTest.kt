package app.keepsky.core.server

import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.flight.DEL
import app.keepsky.core.flight.FlightStore
import app.keepsky.core.flight.Settings
import app.keepsky.core.flight.T0
import app.keepsky.core.flight.departure
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import app.keepsky.core.flight.min
import app.keepsky.core.flight.withInbound
import app.keepsky.core.friends.FriendAlerts
import app.keepsky.core.friends.FriendProfile
import app.keepsky.core.model.ValueStamp
import app.keepsky.core.model.AlertLevel
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightEvent
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.net.list
import app.keepsky.core.net.num
import app.keepsky.core.net.obj
import app.keepsky.core.net.str
import app.keepsky.core.store.Clock
import app.keepsky.core.store.MemoryFileStore
import app.keepsky.core.store.MemorySecretStore
import app.keepsky.core.store.SecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val LOW = "00000000-0000-0000-0000-000000000001"
private const val HIGH = "ffffffff-0000-0000-0000-000000000001"

class DeviceSyncTest {
    private var now = T0 - hours(3)
    private val clock = Clock { now }
    private val server = FakeKeepskyServer { now.epochSecond }

    @After fun stop() = server.close()

    /** One of a person's devices. */
    private inner class Phone(val secrets: MemorySecretStore = MemorySecretStore(), val files: MemoryFileStore = MemoryFileStore(), kept: SecretStore = secrets) {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val flights = FlightStore(scope, files, secrets, clock, { true }, AirportDatabase.shared, { null }, { error("no server") }, io = Dispatchers.Unconfined)
        val sync = DeviceSync(scope, flights, files, kept, clock, Dispatchers.Unconfined) { HttpKeepskyServer(it, OkHttpClient()) }.apply { connect(server.url) }
        init { runBlocking { flights.state.first { it.loaded } } }
        fun list() = flights.state.value.flights + flights.state.value.friendFlights
        fun go() = runBlocking { sync.syncNow(); now += min(2); assertNull(sync.state.value.problem) }
        fun has(f: Flight) = apply { flights.add(f) }
    }

    private fun pair(first: Phone = Phone(), second: Phone = Phone()): Pair<Phone, Phone> = runBlocking {
        first.sync.createKey()
        assertTrue(second.sync.join(first.sync.state.value.key!!))
        first to second
    }

    private fun own(id: String = LOW, number: String = "BA 117") = flight(number, id = id, source = FlightSource.Manual).copy(airlineIata = number.take(2))
    private fun document(phone: Phone): JsonObject {
        val key = SyncKey.read(phone.sync.state.value.key!!)!!
        return KeepskyJson.parseToJsonElement(key.open(server.docs.getValue(key.token).blob)!!) as JsonObject
    }
    private fun put(phone: Phone, text: String) { val key = SyncKey.read(phone.sync.state.value.key!!)!!; val doc = server.docs.getValue(key.token); doc.blob = key.seal(text); doc.version++ }

    // The key, with the fixed values of BackendClientTests.swift and backend/test/crypto.test.ts

    @Test fun `derives and seals what the iPhone and the server do`() {
        val key = SyncKey.of(ByteArray(32) { it.toByte() })
        assertEquals("3f2d4bbd06cca589d53519ed1042cdb974d9e7dbd6f1761bfe7eb5a647e510d3", key.token)
        val blob = "BwcHBwcHBwcHBwcHsZ8Yt4J/qE/vVchDI8zgCOvYhOVHpl0="
        assertEquals("""{"v":1}""", key.open(blob))
        assertEquals(blob, key.seal("""{"v":1}""", ByteArray(12) { 7 }))
        assertNull(SyncKey.make().open(blob))
    }

    @Test fun `a key survives a messy paste, and a wrong one is refused`() {
        val key = SyncKey.make()
        val text = key.text
        assertEquals(key, SyncKey.read(" ${text.take(20)}\n${text.drop(20)} "))
        assertNull(SyncKey.read(text.replaceRange(10, 11, if (text[10] == 'A') "B" else "A")))
        assertNull(SyncKey.read(text.dropLast(3)))
        assertNull(SyncKey.read("hello"))
        assertEquals("SyncKey", key.toString())
    }

    // The iPhone's flight

    private fun place(iata: String, tz: String) = """{"iata":"$iata","icao":"","name":"$iata Airport","city":"$iata","country":"","lat":37.62,"lon":-122.38,"tz":"$tz"}"""
    /** Written the way Swift writes it, with what only the iPhone knows. */
    private val fromPhone = """{"id":"3F2504E0-4F89-41D3-9A0C-0305E82C3301","number":"UA 841","airlineName":"United Airlines","airlineIATA":"UA","callsign":"UAL841",
        "departure":{"airport":${place("SFO", "America/Los_Angeles")},"scheduled":1900000000,"revised":1900001500.5,"terminal":"I","gate":"G12","runwayName":"28R"},
        "arrival":{"airport":${place("NRT", "Asia/Tokyo")},"scheduled":1900039600},
        "phase":"checkIn","phaseIsReported":true,
        "aircraft":{"registration":"N123UA","model":"Boeing 777-200","seats":276,"photoURL":"https://example.com/p.jpg","photoCredit":"A. Person"},
        "inbound":{"number":"UA 5","from":${place("ORD", "America/Chicago")},"departure":1899980000,"departureScheduled":1899980000,"arrival":1899995000,"arrivalScheduled":1899994000,"phase":"enRoute",
          "position":{"lat":40.5,"lon":-100.25,"onGround":false,"reportedAt":1899985000,"source":"adsb.fi"},
          "earlier":[{"number":"UA 4","from":${place("SFO", "America/Los_Angeles")},"to":${place("ORD", "America/Chicago")},"departureScheduled":1899960000,"departure":1899960000,"arrivalScheduled":1899975000,"arrival":1899975000,"phase":"arrived"}]},
        "forecast":{"expectedMinutes":12,"buckets":[0.7,0.1,0.1,0.05,0.05],"reasons":["Inbound late"],"confidence":"medium","computedAt":1899990000},
        "events":[{"id":"3F2504E0-4F89-41D3-9A0C-0305E82C3302","date":1899980000,"kind":"tailAssigned","message":"Tail N123UA"},{"id":"3F2504E0-4F89-41D3-9A0C-0305E82C3303","date":1899980100,"kind":"gateChange","message":"Gate G12","short":"G9 → G12"}],
        "seat":"42K","bookingCode":"QX7PZB","travelReason":"business","source":"live","lastUpdated":1899990000,
        "stamps":{"status":{"source":"AeroDataBox","observedAt":1899990000},"depGate":{"source":"AeroDataBox","observedAt":1899990000,"changedAt":1899980100}},
        "marketingNumbers":["NH 7001"],"isCodeshared":false,"gateLog":[{"side":"dep","gate":"G12","norm":"G12","at":1899980100}]}"""
    private fun json(text: String) = KeepskyJson.parseToJsonElement(text) as JsonObject

    @Test fun `reads the iPhone's flight`() {
        val f = FlightWire.read(json(fromPhone))!!
        assertEquals("3f2504e0-4f89-41d3-9a0c-0305e82c3301", f.id)
        assertEquals(FlightPhase.CheckIn, f.phase)
        assertEquals(1_900_001_500_500, f.departure.revised!!.toEpochMilli())
        assertEquals("G12", f.departure.gate)
        assertEquals(276, f.aircraft!!.seats)
        assertEquals("SFO", f.inbound!!.leg.to.code)
        assertEquals("UA 4", f.inbound!!.earlier.single().number)
        assertEquals(listOf(EventKind.Note, EventKind.GateChange), f.events.map { it.kind })
        assertEquals("42K", f.seat)
        assertEquals("AeroDataBox", f.sourceName)
        assertNull(FlightWire.read(json(fromPhone.replace("\"live\"", "\"demo\""))))
        assertNull(FlightWire.read(json(fromPhone.replace("\"number\":\"UA 841\",", ""))))
    }

    @Test fun `writing it back changes only what changed`() {
        val base = json(fromPhone)
        val f = FlightWire.read(base)!!
        fun rest(j: JsonObject) = numbers(JsonObject(j - "stamps"))
        assertEquals("nothing is lost or moved by reading and writing", rest(base), rest(FlightWire.write(f, base)))

        val later = f.lastUpdated!! + min(30)
        val edited = f.departure { copy(gate = "G14") }.copy(seat = null, lastUpdated = later).let { it.copy(stamps = ValueStamp.after(f, it, it, later)) }
        val out = FlightWire.write(edited, base)
        assertNull(out["seat"])
        assertEquals("G14", out.obj("departure").str("gate"))
        assertEquals("28R", out.obj("departure").str("runwayName"))
        for (key in listOf("callsign", "travelReason", "marketingNumbers", "isCodeshared", "gateLog")) assertEquals(key, base[key], out[key])
        assertEquals("tailAssigned", out.list("events").first().str("kind"))
        assertEquals("https://example.com/p.jpg", out.obj("aircraft").str("photoURL"))
        assertNotNull(out.obj("inbound").obj("position"))
        assertEquals(later.epochSecond.toDouble(), out.obj("stamps").obj("depGate").num("changedAt")!!, 0.0)
        assertEquals(later.epochSecond.toDouble(), out.obj("stamps").obj("status").num("observedAt")!!, 0.0)
        // A gate you typed stays yours, and what nobody confirmed isn't confirmed.
        val typed = f.departure { copy(gate = "G14") }.copy(lastUpdated = later).let { it.copy(stamps = ValueStamp.after(f, it, it.copy(source = FlightSource.Manual, sourceName = "You"), later)) }
        val stamps = FlightWire.write(typed, base).obj("stamps")
        assertEquals("You", stamps.obj("depGate").str("source"))
        assertEquals(1899990000.0, stamps.obj("status").num("observedAt")!!, 0.0)
        assertEquals("You", FlightWire.read(FlightWire.write(typed, base))!!.stamps["depGate"]!!.source)
        assertEquals("a reason only the iPhone knows stays", base["travelReason"], FlightWire.write(f.copy(reason = null), base)["travelReason"])
        // Another plane doesn't keep the photo of the last one.
        assertNull(FlightWire.write(f.copy(aircraft = f.aircraft!!.copy(registration = "N9")), base).obj("aircraft").str("photoURL"))
    }

    /** 1 and 1.0 are the same number. */
    private fun numbers(j: JsonElement): Any? = when (j) {
        is JsonObject -> j.mapValues { numbers(it.value) }
        is kotlinx.serialization.json.JsonArray -> j.map(::numbers)
        is kotlinx.serialization.json.JsonPrimitive -> if (j.isString) j.content else j.content.toDoubleOrNull() ?: j.content
    }

    @Test fun `a flight made here has every part the iPhone insists on`() {
        val f = own().withInbound(late = 30).copy(events = listOf(FlightEvent(now, EventKind.Added, "Added", id = "not-a-uuid")))
        val out = FlightWire.write(f)
        for (key in listOf("id", "number", "airlineName", "airlineIATA", "departure", "arrival", "phase", "phaseIsReported", "events", "source")) assertNotNull(key, out[key])
        for (key in listOf("iata", "icao", "name", "city", "country", "lat", "lon", "tz")) assertNotNull(key, out.obj("departure").obj("airport")!![key])
        for (key in listOf("number", "from", "departure", "departureScheduled", "arrival", "arrivalScheduled", "phase")) assertNotNull(key, out.obj("inbound")!![key])
        assertEquals("a UUID, whatever it was", 36, out.list("events").single().str("id")!!.length)
        assertEquals("manual", out.str("source"))
        assertEquals(FlightWire.digest(f.copy(events = emptyList())), FlightWire.digest(FlightWire.read(FlightWire.write(f.copy(events = emptyList())))!!))
    }

    // Two devices

    @Test fun `a flight, an edit and a delete reach the other device`() {
        val (a, b) = pair()
        a.has(own().copy(seat = "12A", notes = "window")); a.go(); b.go()
        assertEquals("12A", b.list().single().seat)
        b.flights.setDetails(LOW, "14C", null, null); b.go(); a.go()
        assertEquals("14C", a.list().single().seat)
        assertNull(a.list().single().notes)
        a.flights.remove(LOW); a.go(); b.go()
        assertTrue(b.list().isEmpty())
    }

    @Test fun `the server never sees a word of it`() {
        val (a, _) = pair()
        a.has(own().copy(bookingCode = "QX7PZB")); a.go()
        val blob = server.docs.values.single().blob
        assertFalse(String(java.util.Base64.getDecoder().decode(blob), Charsets.ISO_8859_1).contains("QX7PZB"))
        assertFalse(server.docs.keys.single() in a.sync.state.value.key!!)
    }

    @Test fun `of two edits the later one stays, and a flight brought back right after its delete too`() {
        val (a, b) = pair()
        a.has(own()); a.go(); b.go()
        a.flights.setDetails(LOW, "1A", null, null); a.go()
        b.flights.setDetails(LOW, "2B", null, null); b.go(); a.go()
        assertEquals("2B", a.list().single().seat); assertEquals("2B", b.list().single().seat)

        val f = b.list().single()
        b.flights.remove(LOW)
        runBlocking { b.sync.syncNow() }
        b.flights.restore(f)
        runBlocking { b.sync.syncNow() }
        now += min(1); a.go()
        assertEquals(LOW, a.list().single().id)
    }

    @Test fun `the same flight added on both becomes one`() {
        val (a, b) = pair()
        a.has(own(HIGH, "BA 117")); b.has(own(LOW, "BA0117").copy(seat = "3C"))
        a.go(); b.go(); a.go()
        assertEquals(listOf(LOW), a.list().map { it.id }); assertEquals(listOf(LOW), b.list().map { it.id })
        // Yours and the same one shared by a friend stay two.
        a.has(own("00000000-0000-0000-0000-000000000009").copy(friendName = "Sam")); a.go(); b.go()
        assertEquals(2, b.list().size)
        assertEquals("Sam", b.flights.state.value.friendFlights.single().friendName)
        assertEquals(listOf(FriendProfile("Sam")), b.flights.state.value.settings.friends)
    }

    @Test fun `what is chosen for a flight on one phone stays there, and samples do too`() {
        val (a, b) = pair()
        a.flights.updateSettings { it.copy(sampleTrips = true) }
        a.has(own()); a.go(); b.go()
        assertEquals(1, b.list().size)
        a.flights.setAlerts(LOW, AlertLevel.Off)
        b.flights.setDetails(LOW, "5F", null, null); b.go(); a.go()
        val f = a.list().single { !it.isSample }
        assertEquals("5F", f.seat); assertEquals(AlertLevel.Off, f.alerts)
        assertEquals(AlertLevel.All, b.list().single().alerts)
        assertFalse(b.flights.state.value.settings.sampleTrips)
    }

    @Test fun `what the iPhone knows survives an edit here`() {
        val a = Phone()
        runBlocking { a.sync.createKey() }
        a.go()
        put(a, """{"v":1,"entries":[{"id":"3F2504E0-4F89-41D3-9A0C-0305E82C3301","updatedAt":${now.epochSecond},"deleted":false,"flight":$fromPhone},
            {"id":"3F2504E0-4F89-41D3-9A0C-0305E82C3399","updatedAt":${now.epochSecond},"deleted":false,"flight":{"from":"a newer app"}}],
            "settingsJSON":"{\"usesMiles\":true,\"displayName\":\"Mei\",\"alertGates\":false,\"friends\":[{\"name\":\"Sam\",\"alertLevel\":\"justLanded\"}]}","settingsUpdatedAt":${now.epochSecond}}""")
        a.go()
        assertEquals("UA 841", a.list().single().number)
        val s = a.flights.state.value.settings
        assertTrue(s.useMiles); assertEquals("Mei", s.displayName); assertEquals(listOf(FriendProfile("Sam", FriendAlerts.JustLanded)), s.friends)

        a.flights.setDetails(a.list().single().id, "1A", null, null)
        a.flights.updateSettings { it.copy(useMiles = false) }
        a.go()
        val doc = document(a)
        val flight = doc.list("entries").first { it.str("id")!!.endsWith("01") }.obj("flight")
        assertEquals("1A", flight.str("seat")); assertEquals("business", flight.str("travelReason")); assertNotNull(flight!!["gateLog"])
        assertEquals("a flight this app can't read is passed on as it came", "a newer app", doc.list("entries").first { it.str("id")!!.endsWith("99") }.obj("flight").str("from"))
        val settings = json(doc.str("settingsJSON")!!)
        assertEquals("false", settings["usesMiles"].toString()); assertEquals("a switch only the iPhone has", "false", settings["alertGates"].toString())
    }

    @Test fun `joining takes over the settings that are there`() {
        val (a, b) = pair()
        a.flights.updateSettings { it.copy(displayName = "Mei", bufferDomestic = 120) }; a.go()
        a.flights.updateSettings { it.copy(useMiles = true) }; a.go()
        b.go()
        assertEquals("Mei", b.flights.state.value.settings.displayName)
        assertTrue(b.flights.state.value.settings.useMiles)
        a.go()
        assertEquals(120, a.flights.state.value.settings.bufferDomestic)
        // Settings that belong to one phone don't travel.
        a.flights.updateSettings { it.copy(appearance = "light", serverUrl = "https://other.example.com") }; a.go(); b.go()
        assertEquals("dark", b.flights.state.value.settings.appearance); assertEquals("", b.flights.state.value.settings.serverUrl)
    }

    @Test fun `changes made while the server answers are kept, and a device that saved first is merged with`() {
        val (a, b) = pair()
        a.has(own()); a.go(); b.go()
        val other = own("00000000-0000-0000-0000-000000000002", "AI 131").copy(departure = own().departure.copy(airport = DEL))
        a.flights.setDetails(LOW, "9A", null, null)
        // B saves between A's read and A's write, and A gets another flight meanwhile.
        server.before = "PUT /v1/sync" to { a.has(other) }
        a.go()
        assertEquals(2, a.list().size)
        assertEquals(1, document(a).list("entries").size)
        a.go()
        assertEquals(2, document(a).list("entries").size)

        b.has(own("00000000-0000-0000-0000-000000000003", "LH 5"))
        val key = SyncKey.read(a.sync.state.value.key!!)!!
        a.flights.setDetails(LOW, "9B", null, null)
        server.before = "PUT /v1/sync" to { server.docs.getValue(key.token).version += 1 }
        a.go(); b.go(); a.go()
        assertEquals(setOf("BA 117", "AI 131", "LH 5"), a.list().map { it.number }.toSet())
        assertEquals("9B", b.list().first { it.id == LOW }.seat)
    }

    @Test fun `nothing is sent when nothing changed, and not more than once a minute unless asked`() {
        val (a, _) = pair()
        a.has(own()); a.go()
        server.asked.clear()
        a.go()
        assertEquals(listOf("GET /v1/feed"), server.asked)
        runBlocking { a.sync.syncIfDue(); a.sync.syncIfDue() }
        assertEquals(2, server.asked.size)
        // The same after a restart: the ledger is on disk.
        val again = Phone(a.secrets, a.files)
        again.go()
        assertEquals(List(3) { "GET /v1/feed" }, server.asked)
        assertEquals(a.sync.state.value.key, again.sync.state.value.key)
    }

    @Test fun `leaving keeps the flights, and deleting empties the server`() = runBlocking {
        val (a, b) = pair()
        a.has(own()); a.go(); b.go()
        b.sync.leave()
        assertNull(b.sync.state.value.key); assertEquals(1, b.list().size); assertEquals(1, server.docs.size)
        assertTrue(a.sync.deleteFromServer())
        assertTrue(server.docs.isEmpty()); assertNull(a.sync.state.value.key); assertEquals(1, a.list().size)
    }

    @Test fun `says what went wrong and loses nothing`() = runBlocking {
        val a = Phone().has(own())
        a.sync.createKey()
        a.go()
        put(a, "{}")
        a.sync.syncNow()
        assertEquals("Couldn't decrypt the synced data. Check that every device uses the same sync key.", a.sync.state.value.problem)
        server.refuses = 429 to "rate_limited"
        a.sync.syncNow()
        assertEquals("The server is busy. Try again in a minute.", a.sync.state.value.problem)
        assertFalse(a.sync.deleteFromServer())
        assertNotNull(a.sync.state.value.key)
        server.close()
        a.sync.syncNow()
        assertEquals("Couldn't reach the server.", a.sync.state.value.problem)
        assertEquals(1, a.list().size)
    }

    @Test fun `a key that can't be opened right now is never replaced`() = runBlocking {
        val a = Phone()
        a.sync.createKey()
        val before = a.secrets.read("sync_key")
        val shut = Phone(a.secrets, a.files, object : SecretStore by a.secrets { override fun read(name: String): String? = null })
        shut.sync.createKey()
        assertEquals(before, a.secrets.read("sync_key"))
        assertNotNull(shut.sync.state.value.problem)
    }

    @Test fun `settings that can't be read change nothing`() {
        assertNull(SettingsWire.read("nope", Settings()))
        assertEquals(Settings(bufferDomestic = 75), SettingsWire.read("{}", Settings(bufferDomestic = 75)))
    }
}
