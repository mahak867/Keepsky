package app.keepsky.core.keepsake

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.geo.SunMath
import app.keepsky.core.i18n.sentences
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Coord
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// A picture of one finished flight, made only from its real data. The iPhone's rules (KeepskyPrint.swift), without the
// weather on arrival, which this app doesn't know.

/** The sky outside the window, by the sun's height. [color] is what the print is painted in, [ink] what is drawn on it. */
enum class PrintSky(val color: Int) {
    Night(0x0B1530), Twilight(0x5A1450), Golden(0xB4530F), Day(0xDCE8F5);

    val ink: Int get() = if (this == Day) MAT else WHITE

    companion object {
        const val WHITE = 0xFFFFFF
        /** The mat under the caption. */
        const val MAT = 0x0B1220

        fun of(elevation: Double): PrintSky = if (elevation < -12) Night else if (elevation < -0.8) Twilight else if (elevation < 6) Golden else Day

        /** WCAG contrast, 1 to 21. */
        fun contrast(a: Int, b: Int): Double {
            fun light(c: Int): Double {
                fun part(shift: Int) = ((c shr shift and 0xFF) / 255.0).let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
                return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
            }
            return (max(light(a), light(b)) + 0.05) / (min(light(a), light(b)) + 0.05)
        }
    }
}

/** A point in the print's unit square: x to the right, y down. */
data class PrintPoint(val x: Double, val y: Double)

/** Where the plane was at one moment, and what the sky looked like there. [share] is 0 at takeoff, 1 at landing. */
data class PrintSample(val share: Double, val time: Instant, val place: Coord, val sun: Double) {
    val sky: PrintSky get() = PrintSky.of(sun)
}

data class PrintStar(val x: Double, val y: Double, val size: Double, val brightness: Double)

/** The same flight always gives the same print. */
data class Print(
    val flightId: String,
    val number: String,
    val fromCode: String,
    /** Where the flight ended: the diversion airport for a diverted flight. */
    val toCode: String,
    val fromCity: String,
    val toCity: String,
    val date: Instant,
    val zone: ZoneId,
    /** Length of the drawn path. */
    val distanceKm: Double,
    /** Gate to gate. */
    val block: Duration,
    val path: List<Coord>,
    /** The path in the unit square, departure on the left, bow up. */
    val points: List<PrintPoint>,
    /** Share of the distance flown at each of [points]. */
    val shares: List<Double>,
    val samples: List<PrintSample>,
    val stars: List<PrintStar>,
    /** Where the holding loops sit along the trail, one per 30 minutes late, at most 4. */
    val loops: List<Double>,
    val sealNumber: Int,
    val sealCode: String,
    val traits: List<PrintTrait>,
    val diverted: Boolean,
    val sample: Boolean,
) {
    val landingSky: PrintSky get() = samples.last().sky

    /** What TalkBack reads for the picture. */
    val spoken: String
        get() {
            val route = tr("Keepsky print number %@: %@, %@ to %@, %@.", sealNumber, number, fromCity.ifEmpty { fromCode }, toCity.ifEmpty { toCode }, Fmt.dayYear(date, zone))
            return sentences(listOf(route, traits.joinToString(", ") { it.title }))
        }

    companion object {
        const val SAMPLES = 24
        const val SEGMENTS = 96
        private const val MOST_LOOPS = 4
        /** A print is ready this long after landing, or straight away once the flight is at the gate. */
        val readyAfterLanding: Duration = Duration.ofMinutes(15)

        fun isReady(f: Flight, now: Instant): Boolean {
            if (f.isFriend || f.phase == FlightPhase.Cancelled) return false
            val landedLongEnough = now >= FlightClock.landing(f) + readyAfterLanding
            if (f.phase == FlightPhase.Diverted) return f.divertedTo != null && landedLongEnough
            return when (FlightClock.phase(f, now)) {
                FlightPhase.Arrived -> true
                FlightPhase.Landed -> landedLongEnough
                else -> false
            }
        }

        /** [history] is your logbook, for the print's number and for what was new; null when it isn't known. */
        fun of(f: Flight, history: List<Flight>? = null): Print {
            val path = path(f)
            val takeoff = FlightClock.takeoff(f)
            val landing = FlightClock.landing(f).takeIf { it > takeoff } ?: takeoff.plusSeconds(60)
            val samples = samples(path, takeoff, landing)
            val seed = seed(f)
            val end = end(f)
            return Print(
                flightId = f.id, number = f.number, fromCode = f.departure.airport.code, toCode = end.code, fromCity = f.departure.airport.city, toCity = end.city,
                date = f.departure.scheduled, zone = f.departure.airport.zone, distanceKm = length(path),
                block = maxOf(Duration.ZERO, Duration.between(f.departure.best, f.arrival.best)),
                path = path, points = project(path), shares = shares(path), samples = samples, stars = stars(seed, samples),
                loops = loops(f.departure.delayMinutes), sealNumber = sealNumber(f, history ?: listOf(f)), sealCode = sealCode(seed),
                traits = PrintTraits.of(f, samples, path, history).take(PrintTraits.SHOWN),
                diverted = f.phase == FlightPhase.Diverted && f.divertedTo != null, sample = f.isSample,
            )
        }

        /** How many [all] would make, without making them. */
        fun count(flights: List<Flight>, now: Instant): Int =
            flights.count { !it.isSample && isReady(it, now) }.takeIf { it > 0 } ?: flights.count { it.isSample && isReady(it, now) }

        /** Every print in the logbook, newest first. Sample trips and your own are never numbered together. */
        fun all(flights: List<Flight>, now: Instant): List<Print> {
            val (samples, own) = flights.partition { it.isSample }
            val mine = if (own.none { isReady(it, now) }) samples else own
            return mine.filter { isReady(it, now) }.map { of(it, mine) }.sortedWith(compareByDescending(Print::date).thenByDescending(Print::sealNumber))
        }

        /** The traits present, rarest first. */
        fun traits(prints: List<Print>): List<PrintTrait> = PrintTrait.entries.filter { t -> prints.any { t in it.traits } }

        internal fun end(f: Flight): Airport = f.divertedTo?.takeIf { f.phase == FlightPhase.Diverted } ?: f.arrival.airport

        // The path

        /**
         * The great circle, or for a diverted flight the planned route up to where it came closest to the diversion
         * airport, then a kink to it.
         */
        fun path(f: Flight): List<Coord> {
            val planned = GeoMath.greatCircle(f.departure.airport.coord, f.arrival.airport.coord, SEGMENTS)
            val target = f.divertedTo?.takeIf { f.phase == FlightPhase.Diverted }?.coord ?: return planned
            val turn = (SEGMENTS / 10..SEGMENTS * 9 / 10).minBy { GeoMath.distanceKm(planned[it], target) }
            return planned.take(turn + 1) + GeoMath.greatCircle(planned[turn], target, 24).drop(1)
        }

        fun length(path: List<Coord>): Double = path.zipWithNext { a, b -> GeoMath.distanceKm(a, b) }.sum()

        fun shares(path: List<Coord>): List<Double> {
            if (path.size < 2) return path.map { 0.0 }
            val flown = path.zipWithNext { a, b -> GeoMath.distanceKm(a, b) }.runningFold(0.0, Double::plus)
            val total = flown.last()
            return if (total > 0) flown.map { it / total } else flown.indices.map { it.toDouble() / flown.lastIndex }
        }

        /** Moments from takeoff to landing, evenly spread over the distance. */
        fun samples(path: List<Coord>, takeoff: Instant, landing: Instant): List<PrintSample> {
            val shares = shares(path)
            val span = Duration.between(takeoff, landing).toMillis()
            return (0 until SAMPLES).map { i ->
                val share = i / (SAMPLES - 1.0)
                val next = shares.indexOfFirst { it >= share }.let { if (it < 0) path.lastIndex else it }.coerceAtLeast(1)
                val gap = shares[next] - shares[next - 1]
                val place = GeoMath.interpolate(path[next - 1], path[next], if (gap > 0) ((share - shares[next - 1]) / gap).coerceIn(0.0, 1.0) else 0.0)
                val time = takeoff.plusMillis((span * share).toLong())
                PrintSample(share, time, place, SunMath.elevation(place, time))
            }
        }

        // The projection

        /**
         * Azimuthal equidistant around the middle of the route, turned so that it runs from left to right with the great
         * circle's bow up, then scaled into the unit square.
         */
        fun project(path: List<Coord>): List<PrintPoint> {
            if (path.isEmpty()) return emptyList()
            val center = GeoMath.interpolate(path.first(), path.last(), 0.5)
            var points = path.map { raw(it, center) }
            val dx = points.last().x - points.first().x
            val dy = points.last().y - points.first().y
            if (hypot(dx, dy) > 1e-12) {
                val turn = -atan2(dy, dx)
                points = points.map { PrintPoint(it.x * cos(turn) - it.y * sin(turn), it.x * sin(turn) + it.y * cos(turn)) }
            }
            val base = points.first().y
            if (points.sumOf { it.y - base } > 0) points = points.map { PrintPoint(it.x, 2 * base - it.y) }
            return normalize(points)
        }

        /** Every path of a year on one shared projection, not turned. */
        fun overlay(paths: List<List<Coord>>): List<List<PrintPoint>> {
            val all = paths.flatten()
            if (all.isEmpty()) return emptyList()
            // Around the mean direction of all points, so routes on both sides of the date line still meet.
            var x = 0.0; var y = 0.0; var z = 0.0
            for (c in all) {
                val la = GeoMath.rad(c.lat); val lo = GeoMath.rad(c.lon)
                x += cos(la) * cos(lo); y += cos(la) * sin(lo); z += sin(la)
            }
            val center = Coord(GeoMath.deg(atan2(z, hypot(x, y))), GeoMath.deg(atan2(y, x)))
            val flat = normalize(all.map { raw(it, center) })
            var at = 0
            return paths.map { p -> flat.subList(at, at + p.size).also { at += p.size } }
        }

        private fun raw(c: Coord, center: Coord): PrintPoint {
            val d = GeoMath.distanceKm(center, c) / GeoMath.EARTH_RADIUS_KM
            val toward = GeoMath.rad(GeoMath.bearing(center, c))
            return PrintPoint(d * sin(toward), -d * cos(toward))
        }

        private fun normalize(points: List<PrintPoint>): List<PrintPoint> {
            val left = points.minOf { it.x }; val top = points.minOf { it.y }
            val w = points.maxOf { it.x } - left; val h = points.maxOf { it.y } - top
            // The same airport at both ends: a short level line, so there is still something to draw.
            if (max(w, h) <= 1e-12) return points.indices.map { PrintPoint(0.35 + 0.3 * it / max(points.lastIndex, 1), 0.5) }
            val s = 1 / max(w, h)
            return points.map { PrintPoint((it.x - left) * s + (1 - w * s) / 2, (it.y - top) * s + (1 - h * s) / 2) }
        }

        // What makes it this flight's own

        fun loops(delayMinutes: Int): List<Double> = List(min(MOST_LOOPS, max(0, delayMinutes) / 30)) { 0.14 + 0.08 * it }

        /** Only over the night part of the flight. */
        fun stars(seed: ULong, samples: List<PrintSample>): List<PrintStar> {
            val r = PrintRandom(seed)
            return List(140) { PrintStar(r.unit(), r.unit(), 0.6 + r.unit() * 1.6, 0.35 + r.unit() * 0.6) }
                .filter { samples[min(samples.lastIndex, floor(it.x * samples.size).toInt())].sky == PrintSky.Night }
        }

        /** FNV-1a of the flight's id and its scheduled departure. */
        fun seed(f: Flight): ULong = "${f.id}|${f.departure.scheduled.epochSecond}".encodeToByteArray()
            .fold(1_469_598_103_934_665_603uL) { h, b -> (h xor b.toUByte().toULong()) * 1_099_511_628_211uL }

        /** Four characters printed on the seal. */
        fun sealCode(seed: ULong): String {
            val letters = "0123456789ABCDEFGHJKLMNPQRSTUVWXYZ"
            var v = seed
            return buildString { repeat(4) { append(letters[(v % letters.length.toULong()).toInt()]); v /= letters.length.toULong() } }
        }

        /** The flight's place in your logbook: 1 for your first. Cancelled flights don't count. */
        fun sealNumber(f: Flight, among: List<Flight>): Int = 1 + among.count { o ->
            !o.isFriend && o.phase != FlightPhase.Cancelled && o.id != f.id &&
                (o.departure.scheduled < f.departure.scheduled || o.departure.scheduled == f.departure.scheduled && o.id < f.id)
        }

        /** "0042" */
        fun sealLabel(n: Int): String = n.toString().padStart(4, '0')
    }
}

/** SplitMix64: small, and the same on every device. */
class PrintRandom(private var state: ULong) {
    fun next(): ULong {
        state += 0x9E3779B97F4A7C15uL
        var z = state
        z = (z xor (z shr 30)) * 0xBF58476D1CE4E5B9uL
        z = (z xor (z shr 27)) * 0x94D049BB133111EBuL
        return z xor (z shr 31)
    }

    /** From 0 up to 1. */
    fun unit(): Double = (next() shr 11).toDouble() / (1L shl 53)
}
