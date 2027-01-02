package app.keepsky.core.travel

import app.keepsky.core.geo.GeoMath
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Coord
import app.keepsky.core.model.Flight
import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.net.answer
import app.keepsky.core.net.list
import app.keepsky.core.net.num
import app.keepsky.core.net.obj
import app.keepsky.core.net.str
import app.keepsky.core.store.Clock
import app.keepsky.core.store.FileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.ceil

/** A place near the gates, a gate or a terminal, as OpenStreetMap has it. */
@Serializable
data class GuidePlace(
    val kind: Kind, val name: String?, val lat: Double, val lon: Double, val terminal: String? = null, val level: String? = null,
    /** After security, before it, or null when the map doesn't say. */
    val airside: Boolean? = null, val hours: String? = null,
) {
    @Serializable enum class Kind {
        Lounge, Food, Pharmacy, Charging, Quiet, Gate, Terminal;

        val label: String get() = when (this) {
            Lounge -> tr("Lounges"); Food -> tr("Food and drink"); Pharmacy -> tr("Pharmacies"); Charging -> tr("Charging"); Quiet -> tr("Quiet rooms"); Gate, Terminal -> ""
        }
        val singular: String get() = when (this) {
            Lounge -> tr("Lounge"); Food -> tr("Food and drink"); Pharmacy -> tr("Pharmacy"); Charging -> tr("Phone charging"); Quiet -> tr("Prayer or quiet room"); Gate, Terminal -> ""
        }
    }
    val coord: Coord get() = Coord(lat, lon)
    val title: String get() = name ?: kind.singular
}

/** How long it is from one gate to another. Nobody publishes that, so it is worked out from where the gates lie. */
data class GateWalk(val minutes: Int, val likelyTrain: Boolean, val terminalChange: Boolean) {
    companion object {
        /** Corridors are never straight, and a walk with a bag makes about 4.5 km/h. */
        private const val DETOUR = 1.4
        private const val PER_MINUTE = 75.0
        /** Beyond this there is most likely a train: some minutes to wait for it, then about 15 km/h. */
        private const val TRAIN_FROM = 1_500.0

        fun between(a: Coord, b: Coord, terminalChange: Boolean = false): GateWalk {
            val way = GeoMath.distanceKm(a, b) * 1000 * DETOUR
            val train = way > TRAIN_FROM
            val minutes = (if (train) 6 + way / 250 else way / PER_MINUTE) + if (terminalChange) 5 else 0
            return GateWalk(maxOf(2, ceil(minutes).toInt()), train, terminalChange)
        }
    }
}

/** Gates are written in many ways: "A36" in terminal A, "36", "Gate 036". */
object Gates {
    fun terminal(t: String?): String = t.orEmpty().uppercase(Locale.ROOT).replace("TERMINAL", "").filter { it.isLetterOrDigit() }.let { if (it.length > 1 && it[0] == 'T' && it[1].isDigit()) it.drop(1) else it }
    fun sameTerminal(a: String?, b: String?) = terminal(a).let { it.isNotEmpty() && it == terminal(b) }

    private fun gate(g: String): String {
        val bare = g.uppercase(Locale.ROOT).replace("GATE", "").filter { it.isLetterOrDigit() }
        val digits = bare.indexOfFirst { it.isDigit() }
        return if (digits < 0) bare else bare.take(digits) + bare.drop(digits).let { d -> d.takeWhile { it == '0' }.length.let { zeros -> if (zeros < d.length && d[zeros].isDigit()) d.drop(zeros) else d.drop(maxOf(0, zeros - 1)) } }
    }

    private fun ways(g: String, t: String?): Set<String> {
        val bare = gate(g).ifEmpty { return emptySet() }
        val term = terminal(t)
        if (term.length != 1) return setOf(bare)
        return setOf(bare, term + bare) + if (term[0].isLetter() && bare.length > 1 && bare[0] == term[0] && bare[1].isDigit()) setOf(bare.drop(1)) else emptySet()
    }

    /** The mapped gate called [gate]; where two terminals have one, the one in [terminal]. */
    fun find(gate: String, terminal: String?, all: List<GuidePlace>): GuidePlace? {
        val wanted = ways(gate, terminal)
        val hits = all.filter { g -> g.kind == GuidePlace.Kind.Gate && g.name.orEmpty().split(';', ',').any { ref -> ways(ref, g.terminal).any(wanted::contains) } }
        return hits.firstOrNull { sameTerminal(it.terminal, terminal) } ?: hits.firstOrNull()
    }
}

/** What you do at one airport of a flight, and what is near your gate there. */
data class AirportStop(
    val role: Role, val airport: Airport, val terminal: String?, val gate: String?,
    /** On a change of planes, where you come in. */
    val fromTerminal: String? = null, val fromGate: String? = null,
) {
    enum class Role { Departure, Connection, Arrival }

    val title: String get() = when (role) { Role.Departure -> tr("Leaving from %@", airport.code); Role.Connection -> tr("Connecting at %@", airport.code); Role.Arrival -> tr("Arriving at %@", airport.code) }
    val where: String get() = listOfNotNull(terminal?.ifBlank { null }?.let { tr("Terminal %@", it) }, gate?.let { tr("Gate %@", it) } ?: tr("Gate not published yet")).joinToString(" · ")

    companion object {
        fun of(f: Flight, before: ConnectionPlan?, after: ConnectionPlan?): List<AirportStop> {
            val d = f.departure; val a = f.arrival
            val into = before?.takeIf { !it.differentAirport }?.first?.arrival
            val out = after?.takeIf { !it.differentAirport }?.next?.departure
            return listOf(
                AirportStop(if (into == null) Role.Departure else Role.Connection, d.airport, d.terminal, d.gate, into?.terminal, into?.gate),
                if (out == null) AirportStop(Role.Arrival, a.airport, a.terminal, a.gate) else AirportStop(Role.Connection, a.airport, out.terminal, out.gate, a.terminal, a.gate),
            ).filter { it.airport.lat != 0.0 || it.airport.lon != 0.0 }
        }

        /** Nothing is asked about a trip that is booked months ahead. */
        fun isNear(f: Flight, now: Instant): Boolean = now >= f.departure.best - Duration.ofDays(7)
    }
}

data class AirportGuide(val stop: AirportStop, val walk: GateWalk?, val gateIsMapped: Boolean, val measuredFromTerminal: Boolean, val places: List<Near>) {
    data class Near(val place: GuidePlace, val minutes: Int, val otherTerminal: Boolean, val beforeSecurity: Boolean) {
        val detail: String
            get() = listOfNotNull(
                place.kind.singular.takeIf { place.name != null }, place.level?.takeIf { it.length <= 4 }?.let { tr("Level %@", it) },
                if (otherTerminal) tr("In Terminal %@", Gates.terminal(place.terminal)) else null, if (beforeSecurity) tr("Before security") else null,
                place.hours?.takeIf { it.length <= 40 }?.let { if (it == "24/7") tr("Open 24 hours") else it },
            ).joinToString(" · ")
    }

    val walkLine: String?
        get() = walk?.let { w ->
            val to = stop.gate.orEmpty(); val from = stop.fromGate.orEmpty()
            when {
                stop.role == AirportStop.Role.Connection && w.likelyTrain -> tr("About %@ min from gate %@ to gate %@, likely by train or walkway", w.minutes, from, to)
                stop.role == AirportStop.Role.Connection && w.terminalChange -> tr("About %@ min from gate %@ to gate %@, changing terminals", w.minutes, from, to)
                stop.role == AirportStop.Role.Connection -> tr("About %@ min walk from gate %@ to gate %@", w.minutes, from, to)
                w.likelyTrain -> tr("About %@ min from security to gate %@, likely by train or walkway", w.minutes, to)
                else -> tr("About %@ min walk from security to gate %@", w.minutes, to)
            }
        }

    /** What the list can't show, in a sentence. */
    val note: String?
        get() = when {
            places.isEmpty() -> tr("OpenStreetMap has no lounges, food or other places mapped near the gates at %@ yet.", stop.airport.code)
            stop.gate == null || gateIsMapped -> null
            measuredFromTerminal -> tr("Gate %@ isn't on OpenStreetMap, so walks are measured from the middle of the terminal.", stop.gate)
            else -> tr("Gate %@ isn't on OpenStreetMap, so walks are measured from the middle of the airport.", stop.gate)
        }

    /** The nearest of each kind that you can get to, nearest first. */
    fun picks(most: Int = 3): List<Near> = places.groupBy { it.place.kind }.map { it.value.first() }
        .sortedWith(compareBy({ it.otherTerminal || it.beforeSecurity }, { it.minutes }, { it.place.kind })).take(most)

    companion object {
        fun of(stop: AirportStop, mapped: List<GuidePlace>): AirportGuide {
            val terminals = mapped.filter { it.kind == GuidePlace.Kind.Terminal }
            val gate = stop.gate?.let { Gates.find(it, stop.terminal, mapped) }?.coord
            val from = stop.fromGate?.let { Gates.find(it, stop.fromTerminal, mapped) }?.coord
            // Checkpoints are hardly ever mapped. The middle of your terminal is the best there is.
            val security = (if (stop.terminal.isNullOrBlank()) terminals.singleOrNull() else terminals.firstOrNull { Gates.sameTerminal(it.terminal, stop.terminal) || Gates.sameTerminal(it.name, stop.terminal) })?.coord
                ?: mapped.filter { it.kind == GuidePlace.Kind.Gate && Gates.sameTerminal(it.terminal, stop.terminal) }.takeIf { it.isNotEmpty() }?.let { g -> Coord(g.map { it.lat }.average(), g.map { it.lon }.average()) }
            val differ = Gates.terminal(stop.fromTerminal).let { a -> Gates.terminal(stop.terminal).let { b -> a.isNotEmpty() && b.isNotEmpty() && a != b } }
            val walk = when {
                gate == null -> null
                stop.role == AirportStop.Role.Connection -> from?.let { GateWalk.between(it, gate, differ) }
                stop.role == AirportStop.Role.Departure -> security?.let { GateWalk.between(it, gate) }
                else -> null
            }
            val anchor = gate ?: security ?: stop.airport.coord
            val kept = mutableListOf<Near>()
            mapped.filter { it.kind < GuidePlace.Kind.Gate }.map { p ->
                val other = !stop.terminal.isNullOrBlank() && !p.terminal.isNullOrBlank() && !Gates.sameTerminal(p.terminal, stop.terminal)
                val before = stop.role != AirportStop.Role.Arrival && p.airside == false
                val metres = GeoMath.distanceKm(anchor, p.coord) * 1000
                // What you can't easily get to comes after what you can, and is still there.
                Near(p, GateWalk.between(anchor, p.coord).minutes, other, before) to metres + (if (other) 1_500 else 0) + (if (before) 1_100 else 0)
            }.sortedWith(compareBy({ it.second }, { it.first.place.title })).forEach { (n, _) ->
                // The same place as a point and as an outline.
                if (kept.none { k -> k.place.kind == n.place.kind && k.place.name != null && k.place.name.equals(n.place.name, ignoreCase = true) && GeoMath.distanceKm(k.place.coord, n.place.coord) < 0.04 }) kept += n
            }
            return AirportGuide(stop, walk, gate != null, security != null, kept)
        }
    }
}

/** Who knows what is where in an airport. Null means that nobody answered. */
interface AirportMap {
    suspend fun places(a: Airport): List<GuidePlace>?
}

/**
 * OpenStreetMap through one public server, which is a favour and no service: one question per airport, kept for a week,
 * and after a failure none until the next day. A question that has gone out is waited for, also when the card is gone.
 */
class OpenAirportMap(
    client: OkHttpClient, private val files: FileStore, private val clock: Clock = Clock.system, private val address: String = "https://overpass.private.coffee/api/interpreter",
) : AirportMap {
    @Serializable private data class Kept(val asked: Long, val got: Long? = null, val places: List<GuidePlace> = emptyList())

    private val http = client.newBuilder().callTimeout(Duration.ofSeconds(30)).readTimeout(Duration.ofSeconds(30)).build()
    private val one = Mutex()

    override suspend fun places(a: Airport): List<GuidePlace>? = withContext(Dispatchers.IO + NonCancellable) {
        one.withLock {
            val file = "airport-${a.code.filter { it.isLetterOrDigit() }}.json"
            val now = clock.now().toEpochMilli()
            val kept = files.read(file)?.let { runCatching { KeepskyJson.decodeFromString(Kept.serializer(), it) }.getOrNull() }
            fun old() = kept?.takeIf { it.got != null }?.places
            if (kept != null) {
                val age = now - (kept.got ?: 0)
                if (kept.got != null && age in 0 until (if (kept.places.isEmpty()) DAY else 7 * DAY) || now - kept.asked in 0 until DAY) return@withLock old()
            }
            // Noted before asking, so that being closed in the middle still counts as today's question. Without a connection nothing was asked.
            files.write(file, KeepskyJson.encodeToString(Kept.serializer(), (kept ?: Kept(now)).copy(asked = now)))
            val request = Request.Builder().url(address).header("User-Agent", "Keepsky-Android/1.0 (airport guide; at most one request per airport per day)")
                .post(FormBody.Builder().add("data", question(a.coord)).build()).build()
            val found = try { http.newCall(request).answer().takeIf { it.code in 200..299 }?.body?.let(::read) } catch (e: IOException) {
                if (e is UnknownHostException || e is ConnectException || e is NoRouteToHostException) files.write(file, KeepskyJson.encodeToString(Kept.serializer(), kept ?: Kept(0)))
                null
            } ?: return@withLock old()
            files.write(file, KeepskyJson.encodeToString(Kept.serializer(), Kept(now, now, found)))
            found
        }
    }

    companion object {
        private const val DAY = 86_400_000L

        /** Gates and terminals within 4 km, and the places within 250 m of them, which leaves the town's restaurants out. */
        fun question(c: Coord): String {
            val at = String.format(Locale.ROOT, "4000,%.5f,%.5f", c.lat, c.lon)
            val near = "(around.a:250)"
            return "[out:json][timeout:25];(nwr[\"aeroway\"=\"gate\"](around:$at);nwr[\"aeroway\"=\"terminal\"](around:$at);)->.a;" +
                "(nwr[\"amenity\"~\"^(restaurant|cafe|fast_food|bar|pub|food_court|pharmacy|lounge|device_charging_station|place_of_worship)$\"]$near;nwr[\"aeroway\"=\"lounge\"]$near;" +
                "nwr[\"healthcare\"=\"pharmacy\"]$near;nwr[\"shop\"~\"^(chemist|pharmacy)$\"]$near;nwr[\"room\"~\"^(prayer|quiet|multifaith|meditation)$\"]$near;)->.p;.p out center tags;.a out center tags;"
        }

        /** Null when it is no answer: a server that ran out of time says so in a remark, with nothing found. */
        fun read(text: String): List<GuidePlace>? {
            val root = runCatching { KeepskyJson.parseToJsonElement(text) }.getOrNull() ?: return null
            if ((root as? kotlinx.serialization.json.JsonObject)?.containsKey("elements") != true || "error" in root.str("remark").orEmpty().lowercase(Locale.ROOT)) return null
            return root.list("elements").distinctBy { it.str("type") to it.str("id") }.mapNotNull(::place)
        }

        private fun place(e: JsonElement): GuidePlace? {
            val tags = e.obj("tags") ?: return null
            val lat = e.num("lat") ?: e.obj("center").num("lat") ?: return null
            val lon = e.num("lon") ?: e.obj("center").num("lon") ?: return null
            val kind = kind(tags) ?: return null
            val name = when (kind) {
                GuidePlace.Kind.Gate -> tags.str("ref") ?: tags.str("name") ?: return null
                GuidePlace.Kind.Lounge -> tags.str("name") ?: tags.str("brand") ?: tags.str("operator")
                else -> tags.str("name") ?: tags.str("brand")
            }
            val terminal = tags.str("terminal") ?: tags.str("ref").takeIf { kind == GuidePlace.Kind.Terminal }
            return GuidePlace(kind, name?.take(80), lat, lon, terminal, tags.str("level"), when (tags.str("airside")) { "yes" -> true; "no" -> false; else -> null }, tags.str("opening_hours"))
        }

        private fun kind(t: JsonElement): GuidePlace.Kind? {
            val amenity = t.str("amenity")
            return when {
                t.str("aeroway") == "gate" -> GuidePlace.Kind.Gate
                t.str("aeroway") == "terminal" -> GuidePlace.Kind.Terminal
                amenity == "lounge" || t.str("aeroway") == "lounge" -> GuidePlace.Kind.Lounge
                amenity == "pharmacy" || t.str("healthcare") == "pharmacy" || t.str("shop") in setOf("chemist", "pharmacy") -> GuidePlace.Kind.Pharmacy
                amenity == "device_charging_station" -> GuidePlace.Kind.Charging
                amenity == "place_of_worship" || t.str("room") in setOf("prayer", "quiet", "multifaith", "meditation") -> GuidePlace.Kind.Quiet
                amenity in setOf("restaurant", "cafe", "fast_food", "bar", "pub", "food_court") -> GuidePlace.Kind.Food
                else -> null
            }
        }
    }
}

/** The same plan with the walk timed from where the gates really lie. */
fun ConnectionPlan.walking(w: GateWalk): ConnectionPlan {
    val i = steps.indexOfFirst { it.kind == ConnectionPlan.Kind.Walk || it.kind == ConnectionPlan.Kind.Terminal }
    if (i < 0) return this
    val title = if (w.likelyTrain) tr("Train or walkway to gate %@", next.departure.gate.orEmpty()) else steps[i].title
    val changed = steps.toMutableList().also { it[i] = it[i].copy(title = title, minutes = w.minutes) }
    val needed = changed.sumOf { it.minutes }
    return copy(steps = changed, neededMinutes = needed, marginMinutes = layoverMinutes - needed, rating = Connections.rate(layoverMinutes, minimumConnection, layoverMinutes - needed))
}
