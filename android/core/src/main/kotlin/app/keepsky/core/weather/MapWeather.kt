package app.keepsky.core.weather

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import java.time.Duration
import java.time.Instant

/**
 * The weather a flight's map shows, from the airport's own report: where the plane stands until it leaves, then where
 * it is going. Fair weather shows nothing.
 */
data class MapWeather(val kind: Kind, /** How hard it falls, 0 to 1. */ val amount: Double, /** "Light rain in Chennai". */ val words: String, val observed: Instant? = null) {
    enum class Kind { Rain, Snow, Fog }

    internal class Found(val kind: Kind, val amount: Double, val say: (String) -> String)

    companion object {
        /** Reports come every half hour or hour; one much older says nothing about now. */
        private val TOO_OLD = Duration.ofHours(3)

        /** The airport whose weather matters to [f] now. */
        fun airport(f: Flight, now: Instant): Airport? {
            val phase = FlightClock.phase(f, now)
            val to = f.divertedTo ?: f.arrival.airport
            return when {
                phase == FlightPhase.Cancelled -> null
                phase == FlightPhase.Landed || phase == FlightPhase.Arrived -> to.takeIf { Duration.between(f.arrival.best, now) < Duration.ofHours(1) }
                phase.hasDeparted -> to
                else -> f.departure.airport.takeIf { Duration.between(now, f.departure.best) < Duration.ofHours(12) }
            }
        }

        /** [report] is the one of [airport]. */
        fun over(a: Airport, report: AirportWeather?, now: Instant): MapWeather? {
            val seen = report?.observed ?: return null
            if (Duration.between(seen, now) > TOO_OLD) return null
            val falls = read(report.weather) ?: return null
            return MapWeather(falls.kind, falls.amount, falls.say(a.place), seen)
        }

        /** Reads a report's weather groups, such as "-RA BR". Groups for the area around (VC) and for earlier (RE) aren't what falls there now. */
        internal fun read(code: String?): Found? {
            val groups = code.orEmpty().uppercase().split(' ').filter { it.isNotEmpty() && !it.startsWith("VC") && !it.startsWith("RE") }
            fun first(vararg marks: String) = marks.firstNotNullOfOrNull { m -> groups.firstOrNull { m in it } }
            fun hard(g: String) = if (g.startsWith("+")) 1.0 else if (g.startsWith("-")) 0.35 else 0.65
            val snow = first("SN", "SG", "PL")
            val rain = first("RA", "GR", "GS")
            first("TS")?.let { return Found(Kind.Rain, if (rain != null || snow != null) maxOf(0.7, hard(it)) else 0.3) { city -> tr("Thunderstorm in %@", city) } }
            snow?.let { g -> return Found(Kind.Snow, hard(g)) { city -> if (g.startsWith("+")) tr("Heavy snow in %@", city) else if (g.startsWith("-")) tr("Light snow in %@", city) else tr("Snow in %@", city) } }
            rain?.let { g -> return Found(Kind.Rain, hard(g)) { city -> if (g.startsWith("+")) tr("Heavy rain in %@", city) else if (g.startsWith("-")) tr("Light rain in %@", city) else tr("Rain in %@", city) } }
            if (first("DZ") != null) return Found(Kind.Rain, 0.2) { city -> tr("Drizzle in %@", city) }
            if (first("FG") != null) return Found(Kind.Fog, 0.0) { city -> tr("Fog in %@", city) }
            return null
        }
    }
}
