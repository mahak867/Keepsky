package app.keepsky.core.server

import app.keepsky.core.flight.Settings
import app.keepsky.core.friends.FriendAlerts
import app.keepsky.core.friends.FriendProfile
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Aircraft
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Confidence
import app.keepsky.core.model.DelayForecast
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.TravelReason
import app.keepsky.core.model.FlightEvent
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import app.keepsky.core.model.Inbound
import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.model.LivePosition
import app.keepsky.core.model.PlaneLeg
import app.keepsky.core.model.ValueStamp
import app.keepsky.core.net.flag
import app.keepsky.core.net.list
import app.keepsky.core.net.num
import app.keepsky.core.net.obj
import app.keepsky.core.net.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.Instant
import java.util.UUID

// Flights and settings the way the iPhone writes them (Shared/Models.swift, Keepsky/App/AppSettings.swift): its names,
// and times in seconds since 1970. The iPhone knows things Android doesn't, and a newer app may know more. So a flight
// is always written over the JSON it came as, and whatever isn't known here stays in it.

/** [base] with the named parts replaced, or taken out where the new value is null. */
private fun over(base: JsonObject?, vararg parts: Pair<String, JsonElement?>): JsonObject {
    val all = LinkedHashMap(base.orEmpty())
    for ((name, value) in parts) if (value == null) all.remove(name) else all[name] = value
    return JsonObject(all)
}

private fun text(value: String?) = value?.let(::JsonPrimitive)
private fun number(value: Number?) = value?.let(::JsonPrimitive)
private fun time(value: Instant?) = value?.let { JsonPrimitive(it.toEpochMilli() / 1000.0) }

private fun JsonElement?.time(key: String): Instant? = num(key)?.let { Instant.ofEpochMilli(Math.round(it * 1000)) }
/** A part that has to be there. Without it the flight isn't read at all. */
private fun <T : Any> need(value: T?): T = requireNotNull(value)
private inline fun <reified T : Enum<T>> named(value: String?): T? = enumValues<T>().firstOrNull { it.wire == value }

internal object FlightWire {
    /** Null for one that a newer app wrote differently, and for a made-up one, which stays on the device that made it. */
    fun read(j: JsonObject): Flight? = runCatching {
        val source = need(j.str("source"))
        if (source == "demo") return null
        val stamp = j.obj("stamps").obj("status") ?: j.obj("stamps").obj("depTime")
        val departure = end(need(j.obj("departure")))
        Flight(
            id = UUID.fromString(need(j.str("id"))).toString(), number = need(j.str("number")), airlineName = j.str("airlineName").orEmpty(), airlineIata = j.str("airlineIATA").orEmpty(),
            departure = departure, arrival = end(need(j.obj("arrival"))), phase = named<FlightPhase>(j.str("phase")) ?: FlightPhase.Unknown, phaseIsReported = j.flag("phaseIsReported"),
            aircraft = j.obj("aircraft")?.let(::aircraft), position = j.obj("position")?.let(::position), inbound = j.obj("inbound")?.let { inbound(it, departure.airport) },
            forecast = j.obj("forecast")?.let(::forecast), events = j.list("events").mapNotNull(::event),
            seat = j.str("seat"), cabin = j.str("cabin"), bookingCode = j.str("bookingCode"), notes = j.str("notes"), reason = named<TravelReason>(j.str("travelReason")),
            source = if (source == "live") FlightSource.Live else FlightSource.Manual, sourceName = stamp.str("source") ?: if (source == "live") "AeroDataBox" else tr("You"),
            lastUpdated = j.time("lastUpdated"), operatingNumber = j.str("operatingNumber"), divertedTo = j.obj("divertedTo")?.let(::airport), friendName = j.str("friendName"),
            stamps = ValueStamp.Value.entries.mapNotNull { v -> j.obj("stamps").obj(v.wire)?.let { s -> s.time("observedAt")?.let { v.wire to ValueStamp(s.str("source").orEmpty(), it, s.time("changedAt")) } } }.toMap(),
        )
    }.getOrNull()

    /** [f] over [base], the same flight as the other devices have it. */
    fun write(f: Flight, base: JsonObject? = null): JsonObject {
        val imported = f.source == FlightSource.Manual && base.str("source") == "imported"
        return over(
            base, "id" to text(f.id.uppercase()), "number" to text(f.number), "airlineName" to text(f.airlineName), "airlineIATA" to text(f.airlineIata),
            "departure" to end(f.departure, base.obj("departure")), "arrival" to end(f.arrival, base.obj("arrival")), "phase" to text(f.phase.wire), "phaseIsReported" to JsonPrimitive(f.phaseIsReported),
            "aircraft" to f.aircraft?.let { aircraft(it, base.obj("aircraft")) }, "position" to f.position?.let(::position), "inbound" to f.inbound?.let { inbound(it, base.obj("inbound")) },
            "forecast" to f.forecast?.let(::forecast), "events" to events(f.events, base.list("events")),
            "seat" to text(f.seat), "cabin" to text(f.cabin), "bookingCode" to text(f.bookingCode), "notes" to text(f.notes), "travelReason" to (text(f.reason?.wire) ?: base?.get("travelReason")),
            "source" to text(if (imported) "imported" else f.source.wire), "lastUpdated" to time(f.lastUpdated), "operatingNumber" to text(f.operatingNumber),
            "divertedTo" to f.divertedTo?.let(::airport), "friendName" to text(f.friendName), "stamps" to stamps(f, base),
        )
    }

    /** What tells one state of a flight from another. Where a value came from isn't part of it. */
    fun digest(f: Flight): String = Sealing.hex(Sealing.sha256(over(write(f), "stamps" to null).toString().toByteArray()))

    private fun airport(j: JsonObject) = Airport(
        iata = need(j.str("iata") ?: "".takeIf { j.str("icao") != null }), icao = j.str("icao").orEmpty(), name = j.str("name").orEmpty(), city = j.str("city").orEmpty(), country = j.str("country").orEmpty(),
        lat = need(j.num("lat")), lon = need(j.num("lon")), tz = need(j.str("tz")),
    )
    private fun airport(a: Airport) = over(
        null, "iata" to text(a.iata), "icao" to text(a.icao), "name" to text(a.name), "city" to text(a.city), "country" to text(a.country), "lat" to number(a.lat), "lon" to number(a.lon), "tz" to text(a.tz),
    )

    private fun end(j: JsonObject) = Endpoint(
        airport(need(j.obj("airport"))), need(j.time("scheduled")), j.time("revised"), j.time("actual"), j.time("runway"), j.str("terminal"), j.str("gate"), j.str("baggageBelt"), j.str("checkInDesk"),
    )
    private fun end(e: Endpoint, base: JsonObject?) = over(
        base, "airport" to airport(e.airport), "scheduled" to time(e.scheduled), "revised" to time(e.revised), "actual" to time(e.actual), "runway" to time(e.runway),
        "terminal" to text(e.terminal), "gate" to text(e.gate), "baggageBelt" to text(e.baggageBelt), "checkInDesk" to text(e.checkInDesk),
    )

    private fun aircraft(j: JsonObject) = Aircraft(j.str("registration"), j.str("icao24"), j.str("model"), j.str("typeCode"), j.num("ageYears"), j.num("seats")?.toInt(), j.str("operatorName"))
    /** The photo and the dates belong to one plane, so they go when another takes its place. */
    private fun aircraft(a: Aircraft, base: JsonObject?) = over(
        base.takeIf { it.str("registration") == a.registration }, "registration" to text(a.registration), "icao24" to text(a.icao24), "model" to text(a.model), "typeCode" to text(a.typeCode),
        "ageYears" to number(a.ageYears), "seats" to number(a.seats), "operatorName" to text(a.operatorName),
    )

    private fun position(j: JsonObject) = LivePosition(
        need(j.num("lat")), need(j.num("lon")), j.num("altitudeFt"), j.num("groundSpeedKt"), j.num("trackDeg"), j.num("verticalRateFpm"), j.flag("onGround"), need(j.time("reportedAt")), j.str("source").orEmpty(),
    )
    private fun position(p: LivePosition) = over(
        null, "lat" to number(p.lat), "lon" to number(p.lon), "altitudeFt" to number(p.altitudeFt), "groundSpeedKt" to number(p.groundSpeedKt), "trackDeg" to number(p.trackDeg),
        "verticalRateFpm" to number(p.verticalRateFpm), "onGround" to JsonPrimitive(p.onGround), "reportedAt" to time(p.reportedAt), "source" to text(p.source),
    )

    /** The iPhone leaves out where the plane's last leg goes: to where yours starts. */
    private fun inbound(j: JsonObject, to: Airport) = Inbound(leg(j, to), j.list("earlier").mapNotNull { e -> (e as? JsonObject)?.let { runCatching { leg(it, airport(need(it.obj("to")))) }.getOrNull() } })
    private fun leg(j: JsonObject, to: Airport) = PlaneLeg(
        need(j.str("number")), airport(need(j.obj("from"))), to, need(j.time("departureScheduled")), need(j.time("departure")), need(j.time("arrivalScheduled")), need(j.time("arrival")),
        named<FlightPhase>(j.str("phase")) ?: FlightPhase.Unknown,
    )
    private fun leg(l: PlaneLeg, base: JsonObject? = null) = over(
        base, "number" to text(l.number), "from" to airport(l.from), "departureScheduled" to time(l.departureScheduled), "departure" to time(l.departure),
        "arrivalScheduled" to time(l.arrivalScheduled), "arrival" to time(l.arrival), "phase" to text(l.phase.wire),
    )
    private fun inbound(i: Inbound, base: JsonObject?) = over(
        leg(i.leg, base.takeIf { it.str("number") == i.leg.number && it.time("departureScheduled") == i.leg.departureScheduled }),
        "earlier" to JsonArray(i.earlier.map { over(leg(it), "to" to airport(it.to)) }).takeIf { it.isNotEmpty() },
    )

    private fun forecast(j: JsonObject) = DelayForecast(
        need(j.num("expectedMinutes")).toInt(), j.list("buckets").mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() }, j.list("reasons").mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
        named<Confidence>(j.str("confidence")) ?: Confidence.Low, need(j.time("computedAt")),
    )
    private fun forecast(f: DelayForecast) = over(
        null, "expectedMinutes" to number(f.expectedMinutes), "buckets" to JsonArray(f.buckets.map(::JsonPrimitive)), "reasons" to JsonArray(f.reasons.map(::JsonPrimitive)),
        "confidence" to text(f.confidence.wire), "computedAt" to time(f.computedAt),
    )

    /** A kind that only the iPhone has reads as a note. */
    private fun event(j: JsonElement): FlightEvent? = runCatching {
        FlightEvent(need(j.time("date")), named<EventKind>(j.str("kind")) ?: EventKind.Note, need(j.str("message")), j.str("short"), need(j.str("id")).lowercase())
    }.getOrNull()
    private fun events(events: List<FlightEvent>, base: List<JsonElement>): JsonArray {
        val before = base.associateBy { it.str("id")?.lowercase() }
        return JsonArray(events.map { e ->
            before[e.id.lowercase()] ?: over(null, "id" to text(uuid(e.id)), "date" to time(e.at), "kind" to text(e.kind.wire), "message" to text(e.message), "short" to text(e.short))
        })
    }

    /** The iPhone reads nothing but a UUID here, and one flight that it can't read is one it doesn't show. */
    private fun uuid(id: String): String = (runCatching { UUID.fromString(id) }.getOrNull() ?: UUID.nameUUIDFromBytes(id.toByteArray())).toString().uppercase()

    /** Which source said it and when, as the iPhone keeps it for each value. */
    private fun stamps(f: Flight, base: JsonObject?): JsonObject? {
        val before = base.obj("stamps")
        val seen = f.lastUpdated ?: return before
        val old = base?.let(::read)
        val now = listOf<Triple<String, Any?, Any?>>(
            Triple("status", f.phase, old?.phase), Triple("depTime", f.departure.best, old?.departure?.best), Triple("arrTime", f.arrival.best, old?.arrival?.best),
            Triple("depGate", f.departure.gate, old?.departure?.gate), Triple("arrGate", f.arrival.gate, old?.arrival?.gate), Triple("depTerminal", f.departure.terminal, old?.departure?.terminal),
            Triple("arrTerminal", f.arrival.terminal, old?.arrival?.terminal), Triple("belt", f.arrival.baggageBelt, old?.arrival?.baggageBelt), Triple("aircraft", f.aircraft?.registration, old?.aircraft?.registration),
        ).mapNotNull { (name, value, was) ->
            val last = before.obj(name)
            val confirmed = last.time("observedAt")
            // Its own stamp, unless the value has changed since: then the flight's last check is all that is known.
            val own = f.stamps[name]?.takeIf { value == was || confirmed == null || it.seen > confirmed }
            val at = own?.seen ?: seen
            if (value == null || confirmed != null && confirmed >= at) return@mapNotNull null
            val changed = own?.changed ?: if (old != null && value == was) last.time("changedAt") ?: at else at
            name to over(last, "source" to text(own?.source ?: f.sourceName), "observedAt" to time(at), "changedAt" to time(changed))
        }
        return over(before, *now.toTypedArray()).takeIf { it.isNotEmpty() }
    }
}

/** The settings both apps have. The iPhone's others stay as they are in the text they come in. */
internal object SettingsWire {
    fun write(s: Settings, base: String? = null): String {
        val r = s.routine
        return over(
            base?.let(::parse), "displayName" to text(s.displayName), "usesMiles" to JsonPrimitive(s.useMiles), "citizenship" to text(s.citizenship),
            "alertCheckIn" to JsonPrimitive(s.checkInReminder), "alertBoarding" to JsonPrimitive(s.boardingReminder), "alertWhenToLeave" to JsonPrimitive(s.leaveReminder),
            "alertInbound" to JsonPrimitive(s.earlyWarnings), "alertFriends" to JsonPrimitive(s.alertFriends), "alertMorningBrief" to JsonPrimitive(s.morningSummary),
            "bufferDomestic" to number(s.bufferDomestic), "bufferInternational" to number(s.bufferInternational), "useRoutine" to JsonPrimitive(s.useRoutine),
            "routine" to over(null, "parking" to number(r.parking), "bagDrop" to number(r.bagDrop), "security" to number(r.security), "lounge" to number(r.lounge), "walkToGate" to number(r.walkToGate)),
            "friends" to JsonArray(s.friends.map { over(null, "name" to text(it.name), "alertLevel" to text(it.alerts.wire)) }),
        ).toString()
    }

    /** [mine] with what the other device chose. Null when it can't be read. */
    fun read(json: String, mine: Settings): Settings? {
        val j = parse(json) ?: return null
        fun on(key: String, else_: Boolean) = if (key in j) j.flag(key) else else_
        fun minutes(from: JsonElement?, key: String, else_: Int) = from.num(key)?.toInt()?.coerceIn(0, 600) ?: else_
        val r = j.obj("routine")
        return mine.copy(
            displayName = if ("displayName" in j) j.str("displayName").orEmpty() else mine.displayName, useMiles = on("usesMiles", mine.useMiles),
            citizenship = if ("citizenship" in j) j.str("citizenship").orEmpty() else mine.citizenship,
            checkInReminder = on("alertCheckIn", mine.checkInReminder), boardingReminder = on("alertBoarding", mine.boardingReminder), leaveReminder = on("alertWhenToLeave", mine.leaveReminder),
            earlyWarnings = on("alertInbound", mine.earlyWarnings), alertFriends = on("alertFriends", mine.alertFriends), morningSummary = on("alertMorningBrief", mine.morningSummary),
            bufferDomestic = minutes(j, "bufferDomestic", mine.bufferDomestic), bufferInternational = minutes(j, "bufferInternational", mine.bufferInternational), useRoutine = on("useRoutine", mine.useRoutine),
            routine = mine.routine.copy(
                parking = minutes(r, "parking", mine.routine.parking), bagDrop = minutes(r, "bagDrop", mine.routine.bagDrop), security = minutes(r, "security", mine.routine.security),
                lounge = minutes(r, "lounge", mine.routine.lounge), walkToGate = minutes(r, "walkToGate", mine.routine.walkToGate),
            ),
            friends = if ("friends" !in j) mine.friends else j.list("friends").mapNotNull { p -> p.str("name")?.let { FriendProfile(it, named<FriendAlerts>(p.str("alertLevel")) ?: FriendAlerts.Basics) } }.distinctBy { it.name },
        )
    }

    fun digest(s: Settings): String = Sealing.hex(Sealing.sha256(write(s).toByteArray()))

    private fun parse(json: String): JsonObject? = runCatching { KeepskyJson.parseToJsonElement(json) as? JsonObject }.getOrNull()
}
