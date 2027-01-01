package app.keepsky.core.weather

import app.keepsky.core.i18n.tr
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * An airport's official forecast (a TAF), read into plain stretches of time and what they mean for flights: fog, low
 * cloud, thunderstorms, snow and strong wind, each as expected, at times, or possible.
 */
class Taf private constructor(val from: Instant, val to: Instant, private val periods: List<Period>) {
    enum class Impact {
        Clear, Minor, Moderate, Severe;

        val label: String
            get() = when (this) {
                Clear -> tr("No weather delays expected")
                Minor -> tr("Minor weather impact")
                Moderate -> tr("Weather delays likely")
                Severe -> tr("Major weather delays likely")
            }
    }

    enum class Hazard {
        Thunderstorms, SnowIce, DenseFog, LowVisibility, LowCloud, Haze, StrongWind, HeavyRain, Dust;

        val label: String
            get() = when (this) {
                Thunderstorms -> tr("Thunderstorms")
                SnowIce -> tr("Snow or ice (de-icing)")
                DenseFog -> tr("Dense fog")
                LowVisibility -> tr("Low visibility")
                LowCloud -> tr("Low cloud")
                Haze -> tr("Haze or mist")
                StrongWind -> tr("Strong wind")
                HeavyRain -> tr("Heavy rain")
                Dust -> tr("Dust or sand")
            }
    }

    /** How sure the forecast is: what prevails, a TEMPO group, or a PROB30 or PROB40 group. */
    enum class Likelihood { Possible, AtTimes, Expected }

    data class Conditions(
        val visibilityM: Int? = null, val ceilingFt: Int? = null, val weather: List<String> = emptyList(), val windKt: Int? = null, val gustKt: Int? = null,
        /** The weather, or the ceiling, of earlier groups ends. */
        val clearsWeather: Boolean = false, val clearsCloud: Boolean = false,
        /** The group lists its cloud layers, so they take the place of the earlier ones. */
        val statesCloud: Boolean = false,
    )

    internal enum class Kind { Base, From, Becoming, Temporary, Probability }
    internal class Period(val kind: Kind, val start: Instant, var end: Instant, val probability: Int? = null) {
        var conditions = Conditions()
        val isOverlay get() = kind == Kind.Temporary || kind == Kind.Probability
    }

    data class Assessment(val impact: Impact, val hazard: Hazard?, val likelihood: Likelihood, val probability: Int?) {
        /** "Dense fog", "Thunderstorms, at times", "Thunderstorms, 30% chance". */
        val phrase: String
            get() = when {
                hazard == null -> impact.label
                likelihood == Likelihood.Expected -> hazard.label
                likelihood == Likelihood.AtTimes -> tr("%@, at times", hazard.label)
                probability != null -> tr("%@, %@% chance", hazard.label, probability)
                else -> tr("%@, possible", hazard.label)
            }

        /** Worse, or as bad and surer. */
        internal fun beats(o: Assessment) = impact > o.impact || impact == o.impact && impact > Impact.Clear && likelihood > o.likelihood

        /** Minutes a forecast like this tends to add to a departure, by how sure it is. */
        val usualDelay: Double
            get() {
                val whole = when (impact) { Impact.Clear -> 0.0; Impact.Minor -> 8.0; Impact.Moderate -> 25.0; Impact.Severe -> 50.0 }
                return whole * when (likelihood) { Likelihood.Expected -> 1.0; Likelihood.AtTimes -> 0.6; Likelihood.Possible -> (probability ?: 30) / 100.0 }
            }
    }

    data class Window(val start: Instant, val end: Instant, val assessment: Assessment)

    fun covers(at: Instant) = at >= from && at < to

    /** The first group, then each FM (everything anew) and BECMG (a change) up to then. */
    private fun prevailing(at: Instant): Conditions {
        var c = periods.first { it.kind == Kind.Base }.conditions
        for (p in periods.filter { it.kind == Kind.From || it.kind == Kind.Becoming }.sortedBy { it.start }) if (p.start <= at) c = merge(if (p.kind == Kind.From) Conditions() else c, p.conditions)
        return c
    }

    /** The worst it says for one moment, with what it holds possible. */
    fun at(time: Instant): Assessment {
        if (!covers(time)) return CALM
        val base = prevailing(time)
        var worst = assess(base).let { (i, h) -> Assessment(i, h, Likelihood.Expected, null) }
        for (p in periods) if (p.isOverlay && p.start <= time && time < p.end) {
            val (i, h) = assess(merge(base, p.conditions))
            val a = Assessment(i, h, if (p.kind == Kind.Temporary) Likelihood.AtTimes else Likelihood.Possible, p.probability)
            if (a.beats(worst)) worst = a
        }
        return worst
    }

    /** The worst within an hour either side, or null when the forecast doesn't reach that far. */
    fun around(time: Instant): Assessment? {
        if (!covers(time)) return null
        var worst = CALM
        for (m in -60L..60L step 15) at(time + Duration.ofMinutes(m)).let { if (it.beats(worst)) worst = it }
        return worst
    }

    /** Stretches that read the same, from [start] to [end] as far as the forecast reaches. */
    fun windows(start: Instant, end: Instant): List<Window> {
        val last = minOf(end, to)
        var t = maxOf(start, from)
        val out = mutableListOf<Window>()
        while (t < last) {
            // Forecasts change on the hour, so the stretches end on full and half hours.
            val next = minOf(last, Instant.ofEpochSecond((t.epochSecond / STEP + 1) * STEP))
            val a = at(t)
            if (out.lastOrNull()?.assessment == a) out[out.lastIndex] = out.last().copy(end = next) else out += Window(t, next, a)
            t = next
        }
        return out
    }

    companion object {
        private val CALM = Assessment(Impact.Clear, null, Likelihood.Expected, null)
        private const val STEP = 1800L
        private val PERIOD = Regex("\\d{4}/\\d{4}")
        private val FROM = Regex("FM\\d{6}")
        private val PROB = Regex("PROB(\\d{2})")
        private val WIND = Regex("(?:VRB|\\d{3})(\\d{2,3})(?:G(\\d{2,3}))?(KT|MPS|KMH)")
        private val LAYER = Regex("(FEW|SCT|BKN|OVC|VV)(\\d{3}).*")
        private val DESCRIPTORS = setOf("MI", "PR", "BC", "DR", "BL", "SH", "TS", "FZ")
        private val PHENOMENA = setOf("DZ", "RA", "SN", "SG", "IC", "PL", "GR", "GS", "UP", "BR", "FG", "FU", "VA", "DU", "SA", "HZ", "PY", "PO", "SQ", "FC", "SS", "DS")

        /** Days of the month are placed in the month that brings them nearest to [now]. Null when it can't be read. */
        fun read(raw: String, now: Instant): Taf? {
            val words = raw.uppercase().replace('=', ' ').split(' ', '\n', '\r', '\t').filter { it.isNotEmpty() }
            val first = words.indexOfFirst(PERIOD::matches)
            if (first < 0 || "NIL" in words) return null
            val (from, to) = period(words[first], now) ?: return null
            val periods = mutableListOf(Period(Kind.Base, from, to))
            var i = first + 1
            while (i < words.size) {
                val w = words[i]
                val prob = PROB.matchEntire(w)?.groupValues?.get(1)?.toInt()
                when {
                    FROM.matches(w) -> {
                        time(w.substring(2, 4).toInt(), w.substring(4, 6).toInt(), w.substring(6, 8).toInt(), now)?.let { periods += Period(Kind.From, it, to) }
                        i++
                    }
                    w == "BECMG" || w == "TEMPO" || prob != null -> {
                        val at = if (prob != null && words.getOrNull(i + 1) == "TEMPO") i + 2 else i + 1
                        val span = words.getOrNull(at)?.takeIf(PERIOD::matches)?.let { period(it, now) }
                        if (span != null) periods += Period(if (prob != null) Kind.Probability else if (w == "BECMG") Kind.Becoming else Kind.Temporary, span.first, span.second, prob)
                        i = if (span == null) at else at + 1
                    }
                    // "1 1/2SM" is written as two words.
                    w.length == 1 && w[0].isDigit() && words.getOrNull(i + 1)?.let { it.endsWith("SM") && '/' in it } == true -> {
                        miles(words[i + 1])?.let { part -> periods.last().let { p -> p.conditions = p.conditions.copy(visibilityM = ((w.toInt() + part) * 1609.34).roundToInt()) } }
                        i += 2
                    }
                    else -> { periods.last().let { it.conditions = add(w, it.conditions) }; i++ }
                }
            }
            // What prevails lasts until the next FM group starts.
            val starts = periods.filter { it.kind == Kind.From }.map { it.start }.sorted()
            for (p in periods) if (p.kind == Kind.Base || p.kind == Kind.From) starts.firstOrNull { it > p.start }?.let { p.end = it }
            return Taf(from, to, periods)
        }

        private fun add(w: String, c: Conditions): Conditions {
            when (w) {
                "CAVOK" -> return c.copy(visibilityM = 10_000, clearsWeather = true, clearsCloud = true, weather = emptyList(), ceilingFt = null)
                "NSW" -> return c.copy(clearsWeather = true, weather = emptyList())
                "NSC", "SKC", "NCD", "CLR" -> return c.copy(clearsCloud = true, ceilingFt = null)
            }
            WIND.matchEntire(w)?.let { m ->
                val knots = when (m.groupValues[3]) { "MPS" -> 1.944; "KMH" -> 0.54; else -> 1.0 }
                return c.copy(windKt = (m.groupValues[1].toInt() * knots).roundToInt(), gustKt = m.groupValues[2].toIntOrNull()?.let { (it * knots).roundToInt() })
            }
            if (w.length == 4 && w.all(Char::isDigit)) return c.copy(visibilityM = if (w.toInt() >= 9999) 10_000 else w.toInt())
            if (w.endsWith("SM")) miles(w)?.let { return c.copy(visibilityM = if (w[0] == 'P') 10_000 else (it * 1609.34).roundToInt()) }
            LAYER.matchEntire(w)?.let { m ->
                val base = m.groupValues[2].toInt() * 100
                val isCeiling = m.groupValues[1] in setOf("BKN", "OVC", "VV")
                return c.copy(statesCloud = true, ceilingFt = if (isCeiling) minOf(c.ceilingFt ?: Int.MAX_VALUE, base) else c.ceilingFt)
            }
            return if (isWeather(w)) c.copy(weather = c.weather + w) else c
        }

        private fun period(w: String, near: Instant): Pair<Instant, Instant>? {
            val start = time(w.substring(0, 2).toInt(), w.substring(2, 4).toInt(), 0, near) ?: return null
            val d = w.substring(5, 7).toInt(); val h = w.substring(7, 9).toInt()
            var end = time(d, h, 0, start) ?: return null
            // Only when it ends in the month after it starts.
            if (end <= start) end = time(d, h, 0, start + Duration.ofDays(15))?.takeIf { it > start } ?: return null
            return (start to end).takeIf { Duration.between(start, end) <= Duration.ofHours(36) }
        }

        private fun time(day: Int, hour: Int, minute: Int, near: Instant): Instant? {
            if (day !in 1..31 || hour !in 0..24 || minute !in 0..59) return null
            val month = YearMonth.from(near.atZone(ZoneOffset.UTC))
            return (-1L..1L).map { month.plusMonths(it) }.filter { day <= it.lengthOfMonth() }
                .map { LocalDate.of(it.year, it.month, day).atStartOfDay(ZoneOffset.UTC).toInstant() + Duration.ofMinutes(hour * 60L + minute) }
                .minByOrNull { abs(Duration.between(near, it).seconds) }
        }

        /** "P6SM", "3SM", "1/2SM", "M1/4SM". */
        private fun miles(w: String): Double? {
            val s = w.removeSuffix("SM").removePrefix("P").removePrefix("M")
            if ('/' !in s) return s.toDoubleOrNull()
            val (n, d) = s.split('/').takeIf { it.size == 2 }?.map { it.toIntOrNull() ?: return null } ?: return null
            // "11/2SM" is one and a half miles without the space.
            return if (d == 0) null else if (n > 9) n / 10 + (n % 10) / d.toDouble() else n / d.toDouble()
        }

        private fun parts(w: String) = w.trimStart('+', '-').removePrefix("VC").chunked(2)

        /** "-RA", "+TSRA", "VCSH", "FZDZ". */
        private fun isWeather(w: String): Boolean {
            val p = parts(w)
            return p.isNotEmpty() && p.size <= 4 && p.all { it in DESCRIPTORS || it in PHENOMENA } && (p.any { it in PHENOMENA } || p == listOf("TS") || p == listOf("SH"))
        }

        /** What conditions like these usually mean for flights, and the main reason. */
        fun assess(c: Conditions): Pair<Impact, Hazard?> {
            var worst: Pair<Impact, Hazard?> = Impact.Clear to null
            fun consider(i: Impact, h: Hazard) { if (i > worst.first) worst = i to h }
            var foggy = false
            for (w in c.weather) {
                val heavy = w.startsWith("+")
                val nearby = w.trimStart('+', '-').startsWith("VC")
                val p = parts(w).toSet()
                if ("TS" in p) consider(if (nearby) Impact.Moderate else Impact.Severe, Hazard.Thunderstorms)
                if ("FZ" in p && ("RA" in p || "DZ" in p)) consider(Impact.Severe, Hazard.SnowIce)
                if ("SN" in p) consider(if (heavy) Impact.Severe else Impact.Moderate, Hazard.SnowIce)
                if (p.any { it in setOf("PL", "GR", "GS", "IC", "SG") }) consider(Impact.Moderate, Hazard.SnowIce)
                if ("SQ" in p || "FC" in p) consider(Impact.Moderate, Hazard.StrongWind)
                if ("DS" in p || "SS" in p) consider(if (heavy) Impact.Severe else Impact.Moderate, Hazard.Dust)
                if (("FG" in p || "BR" in p) && !nearby) foggy = true
                if ("RA" in p && heavy) consider(Impact.Minor, Hazard.HeavyRain)
                if (("DU" in p || "SA" in p) && !nearby) consider(Impact.Minor, Hazard.Dust)
            }
            c.visibilityM?.let {
                if (it < 550) consider(Impact.Severe, if (foggy) Hazard.DenseFog else Hazard.LowVisibility)
                else if (it < 1500) consider(Impact.Moderate, Hazard.LowVisibility)
                else if (it < 5000) consider(Impact.Minor, Hazard.Haze)
            }
            c.ceilingFt?.let { if (it < 200) consider(Impact.Severe, Hazard.LowCloud) else if (it < 500) consider(Impact.Moderate, Hazard.LowCloud) else if (it < 1000) consider(Impact.Minor, Hazard.LowCloud) }
            val wind = c.windKt ?: 0; val gust = c.gustKt ?: 0
            if (gust >= 40 || wind >= 30) consider(Impact.Moderate, Hazard.StrongWind) else if (gust >= 30 || wind >= 25) consider(Impact.Minor, Hazard.StrongWind)
            return worst
        }

        /** Only what a group states changes. */
        private fun merge(base: Conditions, change: Conditions) = Conditions(
            visibilityM = change.visibilityM ?: base.visibilityM,
            ceilingFt = if (change.statesCloud || change.clearsCloud) change.ceilingFt else base.ceilingFt,
            weather = change.weather.ifEmpty { if (change.clearsWeather) emptyList() else base.weather },
            windKt = change.windKt ?: base.windKt, gustKt = if (change.windKt != null) change.gustKt else base.gustKt,
        )
    }
}
