package app.keepsky.core.data

import app.keepsky.core.feed.FeedServer
import app.keepsky.core.flight.BoardRow
import app.keepsky.core.flight.FlightNumber
import app.keepsky.core.flight.FlightProblem
import app.keepsky.core.flight.PlaneHistory
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Aircraft
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightEvent
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import app.keepsky.core.model.Inbound
import app.keepsky.core.model.LivePosition
import app.keepsky.core.net.HttpAnswer
import app.keepsky.core.net.answer
import app.keepsky.core.net.flag
import app.keepsky.core.net.list
import app.keepsky.core.net.num
import app.keepsky.core.net.obj
import app.keepsky.core.net.parseTimestamp
import app.keepsky.core.net.str
import app.keepsky.core.store.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * AeroDataBox, asked through Keepsky's own server (backend/src/lookup.ts). That holds the key, shares answers between
 * people and keeps the month's plan whole. So an answer can be a little old: each comes with the time it was fetched,
 * and that time is what the app shows. [token] is a random key made for lookups only, so that they can't be matched to
 * a feed account or to synced flights.
 */
class AeroDataBoxSource(
    baseUrl: String,
    private val token: () -> String,
    private val airports: Lazy<AirportDatabase> = AirportDatabase.shared,
    client: OkHttpClient = OkHttpClient(),
    private val clock: Clock = Clock.system,
) : FlightDataSource {
    override val name = "AeroDataBox"
    override val isSample = false

    private val base = requireNotNull(FeedServer.parse(baseUrl)) { "Not a server address" }

    // A redirect would carry the key to another host.
    private val client = client.newBuilder().followRedirects(false).callTimeout(Duration.ofSeconds(25)).build()

    // Requests

    /** [data] is as AeroDataBox sent it, when Keepsky's server asked at [fetchedAt]. */
    private class Answer(val data: JsonElement, val fetchedAt: Instant, val until: Instant)

    /** An answer is used again until the server would ask for a new one, and for a moment after a lookup in any case. */
    private val kept = object : LinkedHashMap<String, Answer>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Answer>) = size > 24
    }

    /** One question, such as "flights/BA117/2027-02-03". */
    private suspend fun ask(vararg question: String): Answer {
        val path = question.joinToString("/")
        synchronized(kept) { kept[path] }?.takeIf { it.until > clock.now() }?.let { return it }
        val got = send("lookup", *question)
        val json = runCatching { Json.parseToJsonElement(got.body) as? JsonObject }.getOrNull()
        if (got.code !in 200..299) fail(refusal(got.code, json))
        val data = json?.get("data")?.takeUnless { it is JsonPrimitive } ?: fail(Problems.unreadable())
        val now = clock.now()
        // A phone whose clock is behind must not show an answer from the future.
        val fetchedAt = minOf(json.num("fetchedAt")?.toLong()?.let(Instant::ofEpochSecond) ?: fail(Problems.unreadable()), now)
        val freshUntil = json.num("freshUntil")?.toLong()?.let(Instant::ofEpochSecond) ?: now
        val answer = Answer(data, fetchedAt, freshUntil.coerceIn(now + Duration.ofSeconds(45), now + Duration.ofHours(1)))
        synchronized(kept) { kept[path] = answer }
        return answer
    }

    private suspend fun send(vararg path: String): HttpAnswer {
        val url = base.newBuilder().addPathSegment("v1").apply { path.forEach(::addPathSegment) }.build()
        val request = Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", "Keepsky-Android/1.0")
            .apply { if (path[0] != "info") header("Authorization", "Bearer ${token()}") }.build()
        return try {
            client.newCall(request).answer()
        } catch (e: IOException) {
            fail(if (e is InterruptedIOException) Problems.timedOut() else Problems.unreachable())
        }
    }

    private fun refusal(code: Int, json: JsonObject?): FlightProblem {
        val back = clock.now() + Duration.ofSeconds(json.num("retryAfter")?.toLong() ?: 86_400)
        return when (json.str("error")) {
            "lookup_off" -> Problems.off()
            "lookup_month_limit" -> Problems.usedUp(back)
            "lookup_person_limit" -> Problems.shareUsed(back)
            // A number or a date it has nothing for, such as a day two years ahead.
            "not_found", "bad_lookup" -> Problems.notFound()
            // A server from before lookups doesn't know the address.
            else -> if (code == 404) Problems.off() else if (code == 429) Problems.overLimit() else Problems.server()
        }
    }

    private fun fail(problem: FlightProblem): Nothing = throw FlightDataException(problem)

    override suspend fun isOn(): Boolean {
        val got = send("info")
        if (got.code !in 200..299) fail(Problems.server())
        val info = runCatching { Json.parseToJsonElement(got.body) as? JsonObject }.getOrNull() ?: fail(Problems.unreadable())
        return info.obj("features").flag("lookup")
    }

    // Flights

    /** A listing under a number that may only be sold by that airline and flown by another. */
    private class Listing(val flight: Flight, val isCodeshare: Boolean?)

    override suspend fun flights(number: String, day: LocalDate): List<Flight> = listings(number, day).map { it.flight }

    private suspend fun listings(number: String, day: LocalDate): List<Listing> {
        val code = FlightNumber.parse(number)?.let { it.airline + it.number } ?: fail(Problems.badNumber())
        val answer = ask("flights", code, day.toString())
        // The same leg can be listed twice; the operating airline's own listing knows best.
        val legs = items(answer.data).mapNotNull { parse(it, answer.fetchedAt) }.sortedWith(compareBy({ it.isCodeshare == true }, { it.flight.departure.scheduled }))
            .fold(emptyList<Listing>()) { legs, next -> if (legs.any { isSameLeg(it.flight, next.flight) }) legs else legs + next }
            .sortedBy { it.flight.departure.scheduled }
        if (legs.isEmpty()) fail(Problems.notFound())
        return legs
    }

    private fun items(json: JsonElement): List<JsonElement> = json as? JsonArray ?: listOf(json)

    private fun isSameLeg(a: Flight, b: Flight): Boolean =
        a.routeKey == b.routeKey && Duration.between(a.departure.scheduled, b.departure.scheduled).abs() < Duration.ofHours(1)

    /** Follows the operating flight when the reader's number is a codeshare, and keeps the reader's number on it. */
    override suspend fun refresh(flight: Flight): Flight {
        val day = localDay(flight)
        val asked = flight.operatingNumber ?: flight.number
        val listing = try {
            pick(listings(asked, day), flight)
        } catch (e: FlightDataException) {
            if (e.problem.kind != FlightProblem.Kind.NotFound || asked == flight.number) throw e
            pick(listings(flight.number, day), flight)
        }
        val listed = listing.flight
        if (!isSameNumber(listed.number, flight.number)) return listed.copy(number = flight.number, operatingNumber = listed.number)
        if (listing.isCodeshare != true) return listed

        val operating = listed.operatingNumber?.let { number ->
            try {
                pick(listings(number, day), flight).flight
            } catch (e: FlightDataException) {
                if (e.problem.kind == FlightProblem.Kind.OverLimit) throw e
                null
            }
        }
        return when {
            operating != null -> operating.copy(number = flight.number, operatingNumber = operating.number)
            // Only the airline that flies it can cancel it.
            listed.phase == FlightPhase.Cancelled -> listed.copy(
                phaseIsReported = false,
                events = listOf(FlightEvent(clock.now(), EventKind.Note, tr(UNCONFIRMED_CANCELLATION, listed.number))),
            )
            else -> listed
        }
    }

    /** The leg that leaves from the flight's own airport, nearest in time. A number that leaves from elsewhere is another flight. */
    private fun pick(listings: List<Listing>, f: Flight): Listing = listings
        .filter { it.flight.departure.airport.code == f.departure.airport.code }
        .minWithOrNull(
            compareBy(
                { it.flight.arrival.airport.code != f.arrival.airport.code && it.flight.arrival.airport.code != f.divertedTo?.code },
                { abs(Duration.between(f.departure.scheduled, it.flight.departure.scheduled).seconds) },
            ),
        ) ?: fail(Problems.notFound())

    override suspend fun inbound(flight: Flight): Inbound? {
        val registration = flight.aircraft?.registration?.filter { it.isLetterOrDigit() || it == '-' }?.ifEmpty { null } ?: return null
        val legs = mutableListOf<Flight>()
        // The plane usually arrives the same day; an early departure's plane came in the evening before.
        for (day in listOf(localDay(flight), localDay(flight).minusDays(1))) {
            try {
                val answer = ask("plane", registration, day.toString())
                legs += items(answer.data).mapNotNull { parse(it, answer.fetchedAt) }.map { it.flight }
            } catch (e: FlightDataException) {
                if (e.problem.kind != FlightProblem.Kind.NotFound) throw e
            }
            if (legs.any { brings(it, flight) }) break
        }
        val last = legs.filter { brings(it, flight) }.maxByOrNull { it.arrival.scheduled } ?: return null
        return Inbound(PlaneHistory.leg(last), PlaneHistory.earlierLegs(legs, last))
    }

    override suspend fun departures(airport: Airport, from: Instant, hours: Int): List<BoardRow> {
        if (airport.iata.length != 3) fail(Problems.notFound())
        // Twelve hours from a whole local hour: the same answer for everyone who looks in that hour.
        val hour = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH", Locale.US).withZone(airport.zone).format(from)
        val until = from + Duration.ofHours(hours.toLong())
        return ask("board", airport.iata, hour).data.list("departures").mapNotNull(::boardRow).filter { it.best >= from && it.scheduled < until }
    }

    private fun boardRow(j: JsonElement): BoardRow? {
        val movement = j.obj("movement") ?: return null
        return BoardRow(
            number = FlightNumber.display(j.str("number") ?: return null), airline = j.obj("airline").str("name").orEmpty(), to = airport(movement.obj("airport")),
            scheduled = time(movement, "scheduledTime") ?: return null, revised = time(movement, "revisedTime"), status = j.str("status").orEmpty(), gate = movement.str("gate"),
        )
    }

    private fun brings(leg: Flight, f: Flight): Boolean {
        val wait = Duration.between(leg.arrival.scheduled, f.departure.scheduled)
        return leg.arrival.airport.code == f.departure.airport.code && leg.phase != FlightPhase.Cancelled &&
            wait > Duration.ZERO && wait < Duration.ofHours(20) && !isSameNumber(leg.number, f.number)
    }

    private fun localDay(f: Flight): LocalDate = f.departure.scheduled.atZone(f.departure.airport.zone).toLocalDate()
    private fun isSameNumber(a: String, b: String) = FlightNumber.compact(a) == FlightNumber.compact(b)

    // Reading an answer

    private fun parse(j: JsonElement, fetchedAt: Instant): Listing? {
        val d = j.obj("departure") ?: return null
        val a = j.obj("arrival") ?: return null
        val number = FlightNumber.display(j.str("number") ?: return null)
        val from = airport(d.obj("airport"))
        val to = airport(a.obj("airport"))
        val departs = time(d, "scheduledTime") ?: time(d, "revisedTime") ?: return null
        val km = j.obj("greatCircleDistance").num("km") ?: GeoMath.distanceKm(from.coord, to.coord)
        val arrives = time(a, "scheduledTime") ?: (departs + Duration.ofMinutes(GeoMath.typicalBlockMinutes(km).toLong()))
        val phase = phase(j.str("status"))
        val operator = operatingNumber(j)?.takeUnless { isSameNumber(it, number) }
        val flight = Flight(
            number = number,
            airlineName = j.obj("airline").str("name").orEmpty(),
            airlineIata = j.obj("airline").str("iata") ?: FlightNumber.parse(number)?.airline.orEmpty(),
            departure = endpoint(d, from, departs, isPast = phase?.hasDeparted == true),
            arrival = endpoint(a, to, arrives, isPast = phase == FlightPhase.Arrived),
            phase = phase ?: FlightPhase.Scheduled,
            phaseIsReported = phase != null,
            aircraft = j.obj("aircraft")?.let { Aircraft(registration = it.str("reg"), icao24 = it.str("modeS")?.lowercase(), model = it.str("model")) },
            position = position(j.obj("location")),
            source = FlightSource.Live,
            sourceName = name,
            lastUpdated = fetchedAt,
            operatingNumber = operator,
        )
        val codeshare = when (j.str("codeshareStatus")?.lowercase()) {
            "iscodeshared" -> true
            "isoperator" -> false
            else -> null
        }
        return Listing(flight, codeshare)
    }

    private fun endpoint(j: JsonObject, airport: Airport, scheduled: Instant, isPast: Boolean): Endpoint {
        val revised = time(j, "revisedTime") ?: time(j, "predictedTime")
        return Endpoint(
            airport = airport, scheduled = scheduled, revised = revised,
            // A time still ahead is an estimate, whatever the status says.
            actual = revised?.takeIf { isPast && it <= clock.now() + Duration.ofMinutes(2) },
            runway = time(j, "runwayTime"),
            terminal = j.str("terminal"), gate = j.str("gate"), baggageBelt = j.str("baggageBelt"), checkInDesk = j.str("checkInDesk"),
        )
    }

    private fun time(j: JsonObject, field: String): Instant? {
        val nested = j.obj(field)
        return if (nested != null) parseTimestamp(nested.str("utc")) ?: parseTimestamp(nested.str("local"))
        else parseTimestamp(j.str(field + "Utc")) ?: parseTimestamp(j.str(field + "Local"))
    }

    private fun airport(j: JsonObject?): Airport = airports.value.resolve(
        iata = j.str("iata"), icao = j.str("icao"), name = j.str("name"), city = j.str("municipalityName") ?: j.str("shortName"),
        countryCode = j.str("countryCode"), lat = j.obj("location").num("lat"), lon = j.obj("location").num("lon"), tz = j.str("timeZone"),
    )

    /** Null when the service doesn't know, which leaves the phase to the clock. */
    private fun phase(status: String?): FlightPhase? = when (status?.lowercase()) {
        "expected", "delayed" -> FlightPhase.Scheduled
        "checkin" -> FlightPhase.CheckIn
        "boarding" -> FlightPhase.Boarding
        "gateclosed" -> FlightPhase.GateClosed
        "departed" -> FlightPhase.TaxiOut
        "enroute", "approaching" -> FlightPhase.EnRoute
        "arrived" -> FlightPhase.Arrived
        "canceled", "cancelled", "canceleduncertain" -> FlightPhase.Cancelled
        "diverted" -> FlightPhase.Diverted
        else -> null
    }

    /** Without the time it was reported a position can't be told from an old one, so it isn't used. */
    private fun position(j: JsonObject?): LivePosition? {
        return LivePosition(
            lat = j.num("lat") ?: return null, lon = j.num("lon") ?: return null,
            altitudeFt = j.obj("altitude").num("feet"), groundSpeedKt = j.obj("groundSpeed").num("kt"), trackDeg = j.obj("trueTrack").num("deg"),
            reportedAt = parseTimestamp(j.str("reportedAtUtc")) ?: return null, source = name,
        )
    }

    private fun operatingNumber(j: JsonElement): String? = listOf("operatingFlight", "operatedBy", "operator", "codeshareOperator").firstNotNullOfOrNull { field ->
        j.str(field)?.takeIf { FlightNumber.parse(it) != null } ?: j.obj(field)?.let { by ->
            val number = by.str("flightNumber") ?: by.str("number") ?: return@let null
            if (number.any(Char::isLetter)) number else (by.obj("airline").str("iata") ?: by.str("airlineIata") ?: by.str("iata"))?.plus(number)
        }
    }?.let(FlightNumber::display)

    private companion object {
        const val UNCONFIRMED_CANCELLATION =
            "%@ shows cancelled for the airline that sells it, but the operating flight hasn't confirmed. Not treating it as cancelled yet."
    }
}
