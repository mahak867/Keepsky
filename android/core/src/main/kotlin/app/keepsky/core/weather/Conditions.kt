package app.keepsky.core.weather

import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.net.answer
import app.keepsky.core.net.list
import app.keepsky.core.net.num
import app.keepsky.core.net.str
import app.keepsky.core.store.Clock
import app.keepsky.core.travel.Countries
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.IOException
import java.io.StringReader
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.xml.parsers.SAXParserFactory
import kotlin.math.abs

/** What the airport's own weather station last reported (a METAR), and its official forecast. */
data class AirportWeather(
    val raw: String, val category: String? = null, val tempC: Double? = null, val windKt: Double? = null, val gustKt: Double? = null,
    val weather: String? = null, val observed: Instant? = null, val taf: String? = null,
) {
    private val wx get() = weather.orEmpty().uppercase(Locale.ROOT)
    private val isIcy get() = "SN" in wx || "FZ" in wx

    /** "Good visibility · 12°C". The pilots' category in everyday words. */
    val line: String?
        get() = listOfNotNull(
            when (category?.uppercase(Locale.ROOT)) {
                "VFR" -> tr("Good visibility"); "MVFR" -> tr("Some low cloud"); "IFR" -> tr("Low cloud or poor visibility"); "LIFR" -> tr("Fog or very low cloud"); else -> null
            },
            tempC?.let(Fmt::temperature),
        ).joinToString(" · ").ifEmpty { null }

    /** What could slow flights down. */
    val concerns: List<String>
        get() = listOfNotNull(
            tr("Thunderstorms").takeIf { "TS" in wx }, tr("Snow or freezing precipitation (de-icing likely)").takeIf { isIcy }, tr("Fog").takeIf { "FG" in wx },
            if ((gustKt ?: 0.0) >= 30) tr("Gusts to %@ kt", gustKt!!.toInt()) else if ((windKt ?: 0.0) >= 25) tr("Strong wind %@ kt", windKt!!.toInt()) else null,
            tr("Low cloud or poor visibility").takeIf { category == "IFR" || category == "LIFR" },
        )

    /** 0 to 1. */
    val severity: Double
        get() = minOf(1.0, (if ("TS" in wx) 0.5 else 0.0) + (if (isIcy) 0.4 else 0.0) + (if (category == "LIFR") 0.35 else if (category == "IFR") 0.2 else 0.0) + (if ((gustKt ?: 0.0) >= 35) 0.25 else 0.0))
}

/** A hold on flights at a US airport, from the FAA. */
data class FaaProgram(val kind: Kind, val airport: String, val reason: String?, val averageMinutes: Int?) {
    enum class Kind { GroundStop, GroundDelay, Closure, Arrivals, Departures, Delay }

    val label: String
        get() = when (kind) {
            Kind.GroundStop -> tr("Ground stop")
            Kind.GroundDelay -> tr("Ground delay program")
            Kind.Closure -> tr("Airport closure")
            Kind.Arrivals -> tr("Arrival delays")
            Kind.Departures -> tr("Departure delays")
            Kind.Delay -> tr("Arrival/departure delays")
        }
    val plain: String
        get() = label + averageMinutes?.let { ", " + tr("averaging %@", Fmt.duration(Duration.ofMinutes(it.toLong()))) }.orEmpty() + reason?.let { ". " + tr("Reason: %@", it.lowercase()) }.orEmpty()

    companion object {
        /** The FAA's list names exceptions only. Null when it can't be read, which is not the same as none. */
        fun read(xml: String): List<FaaProgram>? = runCatching { Reader().also { SAXParserFactory.newInstance().newSAXParser().parse(InputSource(StringReader(xml)), it) }.found }.getOrNull()
    }

    private class Reader : DefaultHandler() {
        val found = mutableListOf<FaaProgram>()
        private val text = StringBuilder()
        private var type = ""
        private var record: MutableMap<String, String>? = null
        private var direction: String? = null

        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
        override fun characters(ch: CharArray, start: Int, length: Int) { text.append(ch, start, length) }
        override fun startElement(uri: String?, local: String?, name: String, a: Attributes) {
            text.setLength(0)
            if (name in RECORDS && record == null) { record = mutableMapOf(); direction = null }
            if (name == "Arrival_Departure") direction = a.getValue("Type")
        }

        override fun endElement(uri: String?, local: String?, name: String) {
            val said = text.toString().trim()
            text.setLength(0)
            val r = record
            if (r == null) { if (name == "Name") type = said.lowercase(Locale.ROOT); return }
            if (name !in RECORDS) { if (said.isNotEmpty()) r[name] = said; return }
            record = null
            val airport = r["ARPT"] ?: return
            val kind = when {
                "ground stop" in type -> Kind.GroundStop
                "ground delay" in type -> Kind.GroundDelay
                "closure" in type -> Kind.Closure
                direction?.startsWith("Arr") == true -> Kind.Arrivals
                direction?.startsWith("Dep") == true -> Kind.Departures
                else -> Kind.Delay
            }
            found += FaaProgram(kind, airport.uppercase(Locale.ROOT), r["Reason"], minutes(r["Avg"]) ?: minutes(r["Max"]) ?: minutes(r["Min"]))
        }

        /** "1 hour and 5 minutes", "45 minutes". */
        private fun minutes(said: String?): Int? {
            fun of(unit: String) = Regex("(\\d+)\\s*$unit").find(said.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
            val h = of("hour"); val m = of("min")
            return if (h == null && m == null) null else (h ?: 0) * 60 + (m ?: 0)
        }
    }
}

private val RECORDS = setOf("Program", "Ground_Delay", "Delay", "Airport")

/** One hour of the forecast where you land, from Open-Meteo. */
data class HourWeather(val time: Instant, val tempC: Double, val rainChance: Int?, val code: Int) {
    enum class Sky { Clear, PartlyCloudy, Cloudy, Fog, Drizzle, Rain, Snow, Thunder, Mixed }

    /** From the WMO's weather codes. */
    val sky: Sky
        get() = when (code) {
            0 -> Sky.Clear; 1, 2 -> Sky.PartlyCloudy; 3 -> Sky.Cloudy; 45, 48 -> Sky.Fog; in 51..57 -> Sky.Drizzle; in 61..67, in 80..82 -> Sky.Rain
            in 71..77, 85, 86 -> Sky.Snow; in 95..99 -> Sky.Thunder; else -> Sky.Mixed
        }
    val words: String
        get() = when (sky) {
            Sky.Clear -> tr("Clear"); Sky.PartlyCloudy -> tr("Partly cloudy"); Sky.Cloudy -> tr("Cloudy"); Sky.Fog -> tr("Fog"); Sky.Drizzle -> tr("Drizzle")
            Sky.Rain -> tr("Rain"); Sky.Snow -> tr("Snow"); Sky.Thunder -> tr("Thunderstorms"); Sky.Mixed -> tr("Mixed weather")
        }

    companion object {
        fun read(json: JsonElement): List<HourWeather> {
            val hourly = (json as? kotlinx.serialization.json.JsonObject)?.get("hourly") as? kotlinx.serialization.json.JsonObject ?: return emptyList()
            fun column(name: String) = (hourly[name] as? JsonArray)?.map { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull() }.orEmpty()
            val temps = column("temperature_2m"); val codes = column("weather_code"); val rain = column("precipitation_probability")
            return column("time").mapIndexedNotNull { i, t ->
                HourWeather(Instant.ofEpochSecond(t?.toLong() ?: return@mapIndexedNotNull null), temps.getOrNull(i) ?: return@mapIndexedNotNull null, rain.getOrNull(i)?.toInt(), codes.getOrNull(i)?.toInt() ?: return@mapIndexedNotNull null)
            }.sortedBy { it.time }
        }

        /** The hour nearest to [at]; null when none is within an hour and a half. */
        fun nearest(hours: List<HourWeather>, at: Instant): HourWeather? = hours.minByOrNull { abs(Duration.between(at, it.time).seconds) }?.takeIf { Duration.between(at, it.time).abs() <= Duration.ofMinutes(90) }

        /** The hour before you land, that hour, and the four after it. */
        fun around(hours: List<HourWeather>, landing: Instant): List<HourWeather> {
            val i = hours.indexOf(nearest(hours, landing) ?: return emptyList())
            return hours.subList(maxOf(0, i - 1), minOf(hours.size, i + 5))
        }
    }
}

/** The FAA speaks for the airports of the United States only. */
val Airport.isAmerican: Boolean get() = icao.startsWith("K") || country == "United States"

/** Weather, hold-ups and holidays at airports. Null means that nobody answered, never that all is well. */
interface Skies {
    suspend fun weather(airport: Airport): AirportWeather?
    suspend fun holds(): List<FaaProgram>?
    /** The hours around [landing], empty when that is further ahead than the forecast. */
    suspend fun landing(airport: Airport, landing: Instant): List<HourWeather>
    /** The public holiday there on the day of [at], or on the day before. */
    suspend fun holiday(airport: Airport, at: Instant): String? = null
    /** What pilots are warned of along the way of [f]. */
    suspend fun hazards(f: Flight): RouteHazards? = null
}

/**
 * The services themselves, asked from the phone: the US weather service for reports from stations all over the world,
 * the FAA, and Open-Meteo. Each only gets the airport, or for pilots' reports the part of the world the flight crosses. Answers are kept for a while, so that several cards ask once.
 */
class WebSkies(client: OkHttpClient, private val clock: Clock = Clock.system, private val landingHours: Boolean = true, private val base: (String) -> String = { "https://$it" }) : Skies {
    private val http = client.newBuilder().callTimeout(Duration.ofSeconds(10)).build()
    private class Kept(val until: Instant, val body: String)
    private val kept = mutableMapOf<String, Kept>()
    private val asking = Mutex()

    private suspend fun get(url: String, keep: Duration): String? = asking.withLock {
        kept[url]?.takeIf { it.until > clock.now() }?.let { return@withLock it.body }
        val answer = try {
            http.newCall(Request.Builder().url(url).header("User-Agent", "Keepsky-Android/1.0").build()).answer()
        } catch (_: IOException) { return@withLock null }
        if (answer.code !in 200..299) return@withLock null
        if (kept.size > 40) kept.values.removeAll { it.until <= clock.now() }
        kept[url] = Kept(clock.now() + keep, answer.body)
        answer.body
    }

    private suspend fun json(url: String, keep: Duration): JsonElement? = get(url, keep)?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() }

    override suspend fun weather(airport: Airport): AirportWeather? {
        val station = airport.icao.uppercase(Locale.ROOT).takeIf { s -> s.length == 4 && s.all { it in 'A'..'Z' || it in '0'..'9' } } ?: return null
        val report = json(base("aviationweather.gov/api/data/metar?ids=$station&format=json&taf=true"), Duration.ofMinutes(5))
        return report?.let(::read)
    }

    override suspend fun holds(): List<FaaProgram>? = get(base("nasstatus.faa.gov/api/airport-status-information"), Duration.ofMinutes(1))?.let(FaaProgram::read)

    override suspend fun landing(airport: Airport, landing: Instant): List<HourWeather> {
        val ahead = Duration.between(clock.now(), landing)
        if (!landingHours || airport.coord.lat == 0.0 && airport.coord.lon == 0.0 || ahead > Duration.ofDays(15) || ahead < Duration.ofHours(-3)) return emptyList()
        fun at(v: Double) = "%.4f".format(Locale.ROOT, v)
        val url = "$OPEN_METEO?latitude=${at(airport.coord.lat)}&longitude=${at(airport.coord.lon)}&hourly=temperature_2m,precipitation_probability,weather_code&timeformat=unixtime&forecast_days=16"
        return json(base(url), Duration.ofMinutes(30))?.let { HourWeather.around(HourWeather.read(it), landing) }.orEmpty()
    }

    override suspend fun hazards(f: Flight): RouteHazards? = withContext(Dispatchers.Default) {
        val now = clock.now()
        val here = RouteHazards.pilotsReport(f)
        val keep = Duration.ofMinutes(30)
        suspend fun ask(what: String, read: (JsonElement) -> List<HazardReport>) = (get(base("aviationweather.gov/api/data/$what"), keep))?.let { body ->
            // Nothing to report comes as an answer without words.
            if (body.isBlank()) emptyList() else runCatching { read(Json.parseToJsonElement(body)) }.getOrNull()
        }
        val lists = buildList {
            add(ask("isigmet?format=json") { RouteHazards.warnings(it, now) })
            if (here) add(ask("airsigmet?format=json") { RouteHazards.warnings(it, now) })
            if (RouteHazards.overTheStates(f)) for (type in listOf("tango", "zulu")) add(ask("gairmet?type=$type&format=json", RouteHazards::forecasts))
            if (here) RouteHazards.box(f)?.let { box -> add(ask("pirep?format=json&age=3&bbox=$box", RouteHazards::pilots)) }
        }
        if (lists.all { it == null }) return@withContext null
        val met = RouteHazards.meet(lists.filterNotNull().flatten(), f, now).map { it.copy(place = RouteHazards.near(it.at, AirportDatabase.shared.value.all)) }
        RouteHazards(met, now, here, lists.any { it == null })
    }

    override suspend fun holiday(airport: Airport, at: Instant): String? {
        val code = Countries.code(airport.country) ?: return null
        val day = at.atZone(airport.zone).toLocalDate()
        val eve = day.minusDays(1)
        val found = listOf(day.year, eve.year).distinct().flatMap { year -> json(base("nagerholidays.com/api/v4/Holidays/$code/$year"), Duration.ofDays(7))?.let(::holidays).orEmpty() }.toMap()
        return found[day.toString()] ?: found[eve.toString()]
    }

    companion object {
        /** Days by name. School and bank days are left out: they don't fill the roads. */
        internal fun holidays(json: JsonElement): List<Pair<String, String>> = (json as? JsonArray).orEmpty().mapNotNull { h ->
            val kinds = h.list("holidayTypes").mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            val date = h.str("date")
            val name = h.str("name")
            if (date == null || name == null || kinds.isNotEmpty() && "Public" !in kinds) null else date to name
        }

        private const val OPEN_METEO = "api.open-meteo.com/v1/forecast"

        fun read(report: JsonElement): AirportWeather? {
            val m = (report as? JsonArray)?.firstOrNull() ?: return null
            return AirportWeather(
                raw = m.str("rawOb").orEmpty(), category = m.str("fltCat"), tempC = m.num("temp"), windKt = m.num("wspd"), gustKt = m.num("wgst"), weather = m.str("wxString"),
                observed = m.num("obsTime")?.toLong()?.let(Instant::ofEpochSecond), taf = m.str("rawTaf"),
            )
        }
    }
}
