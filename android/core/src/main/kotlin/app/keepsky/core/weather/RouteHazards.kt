package app.keepsky.core.weather

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Coord
import app.keepsky.core.model.Flight
import app.keepsky.core.net.num
import app.keepsky.core.net.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

/** Something that could shake the plane or send it round: an area pilots are warned of, or what one pilot met. */
data class HazardReport(
    val source: Source, val kind: Kind, val severity: Severity, val area: List<Coord>,
    /** In feet; null where the report gives no such edge. */
    val base: Double?, val top: Double?, val from: Instant, val to: Instant, val aircraft: String? = null,
) {
    enum class Source { Warning, Forecast, Pilot }
    enum class Kind { Turbulence, Icing, Thunderstorms, Ash }
    enum class Severity { Light, Moderate, Severe }

    val title: String
        get() = when (kind) {
            Kind.Turbulence -> when (severity) { Severity.Light -> tr("Light turbulence"); Severity.Moderate -> tr("Moderate turbulence"); Severity.Severe -> tr("Severe turbulence") }
            Kind.Icing -> when (severity) { Severity.Light -> tr("Light icing"); Severity.Moderate -> tr("Moderate icing"); Severity.Severe -> tr("Severe icing") }
            Kind.Thunderstorms -> tr("Thunderstorms")
            Kind.Ash -> tr("Volcanic ash")
        }

    val height: String?
        get() {
            fun feet(v: Double) = NumberFormat.getIntegerInstance(app.keepsky.core.i18n.Languages.locale).format(Math.round(v / 100) * 100)
            return when {
                base != null && top != null && abs(base - top) < 100 -> tr("At %@ ft", feet(base))
                top != null && (base == null || base <= 0) -> tr("Up to %@ ft", feet(top))
                base != null && top != null -> tr("Between %@ and %@ ft", feet(base), feet(top))
                base != null -> tr("Above %@ ft", feet(base))
                else -> null
            }
        }
}

/** Where and when the flight meets it. [count] says how many reports stand behind one line. */
data class HazardAhead(val report: HazardReport, val starts: Duration, val lasts: Duration, val at: Coord, val count: Int = 1, val place: String? = null) {
    fun timing(f: Flight, now: Instant): String {
        val takeoff = FlightClock.takeoff(f)
        val ahead = Duration.between(now, takeoff + starts)
        val lead = when {
            now > takeoff -> if (ahead < Duration.ofMinutes(5)) tr("On your route now") else tr("In about %@", Fmt.duration(ahead))
            starts < Duration.ofMinutes(5) -> tr("Soon after takeoff")
            else -> tr("About %@ after takeoff", Fmt.duration(starts))
        }
        return if (lasts < Duration.ofMinutes(1)) lead else tr("%@, for about %@", lead, Fmt.duration(lasts))
    }

    val said: String
        get() = when (report.source) {
            HazardReport.Source.Warning -> tr("Pilot warning")
            HazardReport.Source.Forecast -> tr("Pilot forecast")
            HazardReport.Source.Pilot -> trCount(count, "%@ pilot report", "%@ pilot reports")
        }
}

/** What was found, and which of the lists answered. */
data class RouteHazards(val ahead: List<HazardAhead>, val checked: Instant, val pilotsReportHere: Boolean, val partly: Boolean) {
    companion object {
        /** The forecasts reach no further. */
        val REACH: Duration = Duration.ofHours(12)
        private val SLACK: Duration = Duration.ofHours(1)
        private val FRESH: Duration = Duration.ofHours(3)
        private const val NEAR_KM = 40.0
        private const val PILOT_NEAR_KM = 80.0

        class Point(val at: Coord, val feet: Double, val time: Instant)

        /** The way as planned: a climb over 180 km, a descent over 220, and a usual height for the distance in between. */
        fun way(f: Flight, every: Double = 50.0): List<Point> {
            val a = f.departure.airport.coord; val b = f.arrival.airport.coord
            val d = GeoMath.distanceKm(a, b)
            val cruise = if (d < 300) 18_000.0 else if (d < 800) 28_000.0 else if (d < 1_500) 34_000.0 else 37_000.0
            val n = maxOf(1, Math.ceil(d / every).toInt())
            val start = FlightClock.takeoff(f)
            val span = Duration.between(start, FlightClock.landing(f)).coerceAtLeast(Duration.ofMinutes(1))
            return (0..n).map { i ->
                val share = i / n.toDouble(); val s = d * share
                Point(GeoMath.interpolate(a, b, share), minOf(cruise, cruise * s / 180, cruise * (d - s) / 220).coerceAtLeast(0.0), start + Duration.ofMillis((span.toMillis() * share).toLong()))
            }
        }

        /** Pilots' reports come from North America and the North Atlantic, and US forecasts from the 48 states. */
        fun pilotsReport(f: Flight) = way(f, 150.0).any { it.at.lat in 15.0..72.0 && it.at.lon in -170.0..-10.0 }
        fun overTheStates(f: Flight) = way(f, 150.0).any { it.at.lat in 24.0..50.0 && it.at.lon in -126.0..-66.0 }

        /** South, west, north and east of the route, for the pilots' list. Null across the date line, where one box can't say it. */
        fun box(f: Flight): String? {
            val all = way(f, 100.0).map { it.at }
            val west = all.minOf { it.lon }; val east = all.maxOf { it.lon }
            if (east - west > 180) return null
            return listOf(maxOf(-90.0, all.minOf { it.lat } - 1.5), maxOf(-180.0, west - 1.5), minOf(90.0, all.maxOf { it.lat } + 1.5), minOf(180.0, east + 1.5)).joinToString(",") { "%.1f".format(Locale.ROOT, it) }
        }

        fun meet(reports: List<HazardReport>, f: Flight, now: Instant): List<HazardAhead> {
            val way = way(f)
            val left = way.filter { it.time >= now - Duration.ofMinutes(10) }.ifEmpty { return emptyList() }
            val step = Duration.between(way[0].time, way[1].time)
            fun after(p: Point) = Duration.between(way[0].time, p.time)
            val found = reports.distinct().mapNotNull { r ->
                val margin = if (r.source == HazardReport.Source.Pilot) 4_000 else 3_000
                fun sameHeight(p: Point) = p.feet >= (r.base ?: 0.0) - margin && p.feet <= (r.top ?: 60_000.0) + margin
                if (r.source == HazardReport.Source.Pilot) {
                    if (r.severity < HazardReport.Severity.Moderate || Duration.between(r.from, now) !in Duration.ofMinutes(-10)..FRESH) return@mapNotNull null
                    val p = left.minBy { GeoMath.distanceKm(it.at, r.area[0]) }
                    if (GeoMath.distanceKm(p.at, r.area[0]) > PILOT_NEAR_KM || !sameHeight(p)) null else HazardAhead(r, after(p), Duration.ZERO, p.at)
                } else {
                    val hits = left.filter { it.time >= r.from - SLACK && it.time <= r.to + SLACK && sameHeight(it) && distance(it.at, r.area) <= NEAR_KM }
                    if (hits.isEmpty()) null else HazardAhead(r, after(hits.first()), Duration.between(hits.first().time, hits.last().time) + step, hits.first().at)
                }
            }.sortedBy { it.starts }
            // Two of a kind within half an hour are one to somebody in a seat.
            val out = mutableListOf<HazardAhead>()
            for (h in found) {
                val i = out.indexOfLast { o -> o.report.source == h.report.source && o.report.kind == h.report.kind && o.report.severity == h.report.severity && h.starts <= o.starts + o.lasts + Duration.ofMinutes(30) }
                if (i < 0) { out += h; continue }
                val o = out[i]
                out[i] = o.copy(lasts = maxOf(o.starts + o.lasts, h.starts + h.lasts) - o.starts, count = o.count + h.count, report = if (h.report.from > o.report.from) h.report else o.report)
            }
            return out.sortedWith(compareBy<HazardAhead> { it.starts }.thenByDescending { it.report.severity })
        }

        /** A city people know within 250 km. The list has large airports first. */
        fun near(c: Coord, airports: List<Airport>): String? = airports.take(1_500).map { it to GeoMath.distanceKm(c, it.coord) }.minByOrNull { it.second }?.takeIf { it.second < 250 }?.first?.let { it.city.ifEmpty { it.code } }

        // Near things on a flat map around [o], in kilometres.
        private fun flat(c: Coord, o: Coord): Pair<Double, Double> = GeoMath.wrapLon(c.lon - o.lon) * 111.32 * cos(GeoMath.rad(o.lat)) to (c.lat - o.lat) * 110.57

        internal fun distance(p: Coord, area: List<Coord>): Double {
            if (area.size == 1) return GeoMath.distanceKm(p, area[0])
            val pts = area.map { flat(it, p) }
            var inside = false
            if (pts.size > 2) for (i in pts.indices) {
                val a = pts[i]; val b = pts[(i + pts.size - 1) % pts.size]
                if ((a.second > 0) != (b.second > 0) && a.first - a.second * (b.first - a.first) / (b.second - a.second) > 0) inside = !inside
            }
            if (inside) return 0.0
            return (0 until if (pts.size == 2) 1 else pts.size).minOf { i ->
                val a = pts[i]; val b = pts[(i + 1) % pts.size]
                val dx = b.first - a.first; val dy = b.second - a.second
                val t = (dx * dx + dy * dy).let { if (it > 0) (-(a.first * dx + a.second * dy) / it).coerceIn(0.0, 1.0) else 0.0 }
                hypot(a.first + t * dx, a.second + t * dy)
            }
        }

        // Reading the lists

        /** The world's and the United States' warnings (SIGMETs). Outlooks are left out: they cover half a continent. */
        fun warnings(json: JsonElement, now: Instant): List<HazardReport> = rows(json).mapNotNull { j ->
            val type = j.str("airSigmetType").orEmpty().uppercase(Locale.ROOT)
            val kind = kind(j.str("hazard")?.uppercase(Locale.ROOT) ?: return@mapNotNull null) ?: return@mapNotNull null
            val area = area(j).ifEmpty { return@mapNotNull null }
            if ("OUTLOOK" in type) return@mapNotNull null
            val severity = severity(listOfNotNull(j.str("severity"), j.str("qualifier")).joinToString(" ")) ?: severity(j.str("rawAirSigmet") ?: j.str("rawSigmet").orEmpty())?.takeIf { it > HazardReport.Severity.Light }
            val from = time(j, "validTimeFrom", "validFrom") ?: now
            HazardReport(
                HazardReport.Source.Warning, kind, severity ?: if ("AIRMET" in type) HazardReport.Severity.Moderate else HazardReport.Severity.Severe, area,
                feet(j, "altitudeLow1", "altitudeLow2", "base"), feet(j, "altitudeHi1", "altitudeHi2", "top"), from, time(j, "validTimeTo", "validTo") ?: (from + Duration.ofHours(4)),
            )
        }

        /** The US forecasts of bumps and ice in between (G-AIRMETs). Each is for one moment, three hours apart. */
        fun forecasts(json: JsonElement): List<HazardReport> = rows(json).mapNotNull { j ->
            val name = j.str("hazard").orEmpty().uppercase(Locale.ROOT)
            val kind = if (name.startsWith("TURB")) HazardReport.Kind.Turbulence else if (name == "ICE") HazardReport.Kind.Icing else return@mapNotNull null
            val area = area(j).takeIf { it.size > 1 } ?: return@mapNotNull null
            val at = time(j, "validTime", "forecastTime") ?: return@mapNotNull null
            HazardReport(HazardReport.Source.Forecast, kind, severity(j.str("severity").orEmpty()) ?: HazardReport.Severity.Moderate, area, feet(j, "base"), feet(j, "top"), at - Duration.ofMinutes(90), at + Duration.ofMinutes(90))
        }

        /** What pilots said they met (PIREPs). */
        fun pilots(json: JsonElement): List<HazardReport> = rows(json).flatMap { j ->
            val at = Coord(j.num("lat") ?: return@flatMap emptyList(), j.num("lon") ?: return@flatMap emptyList())
            val seen = time(j, "obsTime", "receiptTime") ?: return@flatMap emptyList()
            val raw = j.str("rawOb").orEmpty()
            val level = feet(j, "fltLvl")
            fun part(tag: String) = raw.substringAfter("/$tag ", "").substringBefore('/')
            listOf(Triple(HazardReport.Kind.Turbulence, listOf("tbInt1", "tbInt2"), "TB"), Triple(HazardReport.Kind.Icing, listOf("icgInt1", "icgInt2"), "IC")).mapNotNull { (kind, keys, tag) ->
                val severity = severity(keys.mapNotNull { j.str(it) }.joinToString(" ")) ?: severity(part(tag)) ?: return@mapNotNull null
                val low = if (tag == "TB") "tbBas1" else "icgBas1"; val high = if (tag == "TB") "tbTop1" else "icgTop1"
                HazardReport(HazardReport.Source.Pilot, kind, severity, listOf(at), feet(j, low) ?: level, feet(j, high) ?: level, seen, seen, j.str("acType"))
            }
        }

        private fun rows(json: JsonElement) = (json as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

        private fun kind(h: String): HazardReport.Kind? = when {
            "TURB" in h || h == "MTW" -> HazardReport.Kind.Turbulence
            "ICE" in h || "ICING" in h -> HazardReport.Kind.Icing
            "CONV" in h || h.startsWith("TS") || h == "TC" -> HazardReport.Kind.Thunderstorms
            h == "VA" || "ASH" in h -> HazardReport.Kind.Ash
            else -> null
        }

        private fun severity(said: String): HazardReport.Severity? = said.uppercase(Locale.ROOT).let { u ->
            when {
                "SEV" in u || "EXTRM" in u || "EXTREME" in u -> HazardReport.Severity.Severe
                "MOD" in u -> HazardReport.Severity.Moderate
                "LGT" in u || "LIGHT" in u || "TRACE" in u || "TRC" in u -> HazardReport.Severity.Light
                else -> null
            }
        }

        private fun area(j: JsonObject): List<Coord> {
            fun read(a: JsonArray): List<Coord> = a.mapNotNull { p ->
                when {
                    p is JsonObject -> p.num("lat")?.let { lat -> p.num("lon")?.let { Coord(lat, it) } }
                    p is JsonArray && p.size >= 2 && p[0] is JsonPrimitive -> (p[0] as JsonPrimitive).doubleOrNull?.let { x -> (p[1] as? JsonPrimitive)?.doubleOrNull?.let { y -> if (abs(x) > 90) Coord(y, x) else Coord(x, y) } }
                    else -> null
                }
            }
            val a = (j["coords"] ?: j["points"]) as? JsonArray ?: return emptyList()
            return read((a.firstOrNull() as? JsonArray)?.takeIf { it.firstOrNull() is JsonObject } ?: a)
        }

        private fun time(j: JsonObject, vararg keys: String): Instant? = keys.firstNotNullOfOrNull { k ->
            j.num(k)?.let { Instant.ofEpochSecond((if (it > 1e11) it / 1000 else it).toLong()) } ?: j.str(k)?.let { runCatching { Instant.parse(it) }.getOrNull() }
        }

        /** "FL240", "SFC", 240 (hundreds of feet) or 24000. */
        private fun feet(j: JsonObject, vararg keys: String): Double? = keys.firstNotNullOfOrNull { k ->
            val said = j.str(k)?.uppercase(Locale.ROOT) ?: return@firstNotNullOfOrNull null
            if (said in setOf("SFC", "SURFACE", "GND")) 0.0 else said.removePrefix("FL").toDoubleOrNull()?.let { if (it <= 600) it * 100 else it }
        }
    }
}
