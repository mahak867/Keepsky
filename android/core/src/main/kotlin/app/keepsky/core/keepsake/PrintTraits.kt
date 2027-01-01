package app.keepsky.core.keepsake

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Coord
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import java.time.Duration
import kotlin.math.abs

/**
 * Something that really happened on the flight. Nothing random, nothing bought. From the rarest to the most common: a
 * print shows the first three it earned.
 */
enum class PrintTrait {
    Polar, DateLine, Equator, Sunrise, Sunset, RedEye, ChasingSun, Diverted, UltraLongHaul, NewCountry, Holding, Early, LongHaul, NewAirport;

    val title: String
        get() = when (this) {
            Polar -> tr("Polar")
            DateLine -> tr("Date line")
            Equator -> tr("Equator")
            Sunrise -> tr("Sunrise flight")
            Sunset -> tr("Sunset flight")
            RedEye -> tr("Red-eye")
            ChasingSun -> tr("Chasing the sun")
            Diverted -> tr("Diverted")
            UltraLongHaul -> tr("Ultra long haul")
            NewCountry -> tr("New country")
            Holding -> tr("Holding pattern")
            Early -> tr("Ahead of schedule")
            LongHaul -> tr("Long haul")
            NewAirport -> tr("New airport")
        }

    /** What earned it, in one sentence. */
    val explanation: String
        get() = when (this) {
            Polar -> tr("Flew above the Arctic or Antarctic Circle.")
            DateLine -> tr("Crossed the international date line.")
            Equator -> tr("Crossed the equator.")
            Sunrise -> tr("The sun rose during the flight.")
            Sunset -> tr("The sun set during the flight.")
            RedEye -> tr("Left late at night and flew more than 4 hours.")
            ChasingSun -> tr("Flew west with the sun at nearly the same height most of the way.")
            Diverted -> tr("Landed somewhere other than planned.")
            UltraLongHaul -> tr("Over 12,000 km.")
            NewCountry -> tr("First time in this country in your Passport.")
            Holding -> tr("Left an hour or more late.")
            Early -> tr("Arrived 10 minutes or more early.")
            LongHaul -> tr("Over 6,000 km.")
            NewAirport -> tr("First time at this airport in your Passport.")
        }
}

object PrintTraits {
    const val SHOWN = 3
    /** The sun's upper edge on the horizon, with refraction. */
    private const val HORIZON = -0.833

    /** Every trait the flight earned, rarest first. Without a [history] nothing is said about what was new. */
    fun of(f: Flight, samples: List<PrintSample>, path: List<Coord>, history: List<Flight>?): List<PrintTrait> {
        val km = Print.length(path)
        val (newAirport, newCountry) = if (history == null) false to false else novelty(f, history)
        return PrintTrait.entries.filter {
            when (it) {
                PrintTrait.Polar -> isPolar(samples)
                PrintTrait.DateLine -> crossesDateLine(path)
                PrintTrait.Equator -> crossesEquator(path)
                PrintTrait.Sunrise -> samples.zipWithNext().any { (a, b) -> a.sun < HORIZON && b.sun >= HORIZON }
                PrintTrait.Sunset -> samples.zipWithNext().any { (a, b) -> a.sun > HORIZON && b.sun <= HORIZON }
                PrintTrait.RedEye -> isRedEye(f)
                PrintTrait.ChasingSun -> isChasingSun(path, samples)
                PrintTrait.Diverted -> f.phase == FlightPhase.Diverted && f.divertedTo != null
                PrintTrait.UltraLongHaul -> km > 12_000
                PrintTrait.NewCountry -> newCountry
                PrintTrait.Holding -> f.departure.delayMinutes >= 60
                PrintTrait.Early -> f.arrival.delayMinutes <= -10
                PrintTrait.LongHaul -> km > 6_000 && km <= 12_000
                PrintTrait.NewAirport -> newAirport
            }
        }
    }

    /** Left between 21:00 and 03:00 local time and spent more than 4 hours in the air. */
    fun isRedEye(f: Flight): Boolean {
        val hour = f.departure.best.atZone(f.departure.airport.zone).hour
        return (hour >= 21 || hour < 3) && Duration.between(FlightClock.takeoff(f), FlightClock.landing(f)) > Duration.ofHours(4)
    }

    /** Westbound with the sun up or just setting at takeoff, and within 10 degrees of that height for over 60% of the way. */
    fun isChasingSun(path: List<Coord>, samples: List<PrintSample>): Boolean {
        val start = samples.firstOrNull()?.sun ?: return false
        val east = (path.last().lon - path.first().lon + 540) % 360 - 180
        return start > -6 && east < 0 && samples.count { abs(it.sun - start) <= 10 } > samples.size * 0.6
    }

    fun crossesDateLine(path: List<Coord>): Boolean = path.zipWithNext().any { (a, b) -> abs(b.lon - a.lon) > 180 }

    fun crossesEquator(path: List<Coord>): Boolean = path.zipWithNext().any { (a, b) -> a.lat > 0 && b.lat <= 0 || a.lat < 0 && b.lat >= 0 }

    fun isPolar(samples: List<PrintSample>): Boolean = samples.any { abs(it.place.lat) > 66.5 }

    /** First time at either airport, or in either country, among your earlier flights. */
    private fun novelty(f: Flight, history: List<Flight>): Pair<Boolean, Boolean> {
        val earlier = history.filter { !it.isFriend && it.phase != FlightPhase.Cancelled && it.id != f.id && it.departure.scheduled < f.departure.scheduled }
        val codes = earlier.flatMapTo(HashSet()) { listOf(it.departure.airport.code, Print.end(it).code) }
        val countries = earlier.flatMapTo(HashSet()) { listOf(it.departure.airport.country, Print.end(it).country) }
        val ends = listOf(f.departure.airport, Print.end(f))
        return ends.any { it.code !in codes } to ends.any { it.country.isNotEmpty() && it.country !in countries }
    }
}
