package app.keepsky.core.flight

import app.keepsky.core.i18n.Languages
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Confidence
import app.keepsky.core.model.DelayForecast
import app.keepsky.core.model.Flight
import app.keepsky.core.weather.AirportWeather
import app.keepsky.core.weather.FaaProgram
import app.keepsky.core.weather.Taf
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Our own delay estimate, read from where the plane is and what both airports report. Every minute it adds comes with a reason the traveller can check. */
object DelayPredictor {
    private const val CANCEL_RISK = 0.01
    private val REPORT_HOLDS: Duration = Duration.ofHours(6)

    /** The shortest time between a plane arriving and leaving again. */
    fun minimumTurn(f: Flight): Duration = Duration.ofMinutes(if (f.aircraft?.isWidebody == true) 60 else 35)

    /** The earliest the inbound plane can leave as your flight; null while we don't know where it is. */
    fun readyAt(f: Flight): Instant? = f.inbound?.let { it.leg.arrival + minimumTurn(f) }

    /** What the two airports report. Null where nobody answered. */
    class Around(val departure: AirportWeather? = null, val arrival: AirportWeather? = null, val holds: List<FaaProgram>? = null)

    /** Null when neither your plane nor the airports are known: a guess from nothing would be made up. */
    fun forecast(f: Flight, now: Instant, around: Around = Around()): DelayForecast? {
        val leg = f.inbound?.leg
        val ready = readyAt(f)
        if (leg == null && around.departure == null && around.arrival == null) return null
        val reasons = mutableListOf<String>()
        val airline = max(0, f.departure.delayMinutes)
        if (airline >= 5) reasons += tr("The airline already shows %@ min late.", airline)

        val waiting = if (ready == null) 0.0 else max(0.0, Duration.between(f.departure.scheduled, ready).seconds / 60.0)
        if (leg != null && waiting >= 5) {
            reasons += tr(
                "Your plane lands from %@ at %@ and needs about %@ min to turn around.",
                leg.from.place, Fmt.time(leg.arrival, f.departure.airport.zone), minimumTurn(f).toMinutes(),
            )
        } else if (leg != null && leg.arrivalDelayMinutes >= 15) {
            reasons += tr("Your plane is running %@ min late, but the scheduled turnaround absorbs it.", leg.arrivalDelayMinutes)
        }

        var cancelRisk = CANCEL_RISK
        var held = 0.0
        for (p in around.holds.orEmpty()) if (p.airport == f.departure.airport.iata || p.airport == f.arrival.airport.iata) {
            held = max(held, when (p.kind) {
                FaaProgram.Kind.GroundStop -> 50.0
                FaaProgram.Kind.GroundDelay -> (p.averageMinutes ?: 45).toDouble()
                FaaProgram.Kind.Closure -> 90.0
                else -> (p.averageMinutes ?: 20) * 0.8
            })
            if (p.kind == FaaProgram.Kind.GroundStop) cancelRisk += 0.08 else if (p.kind == FaaProgram.Kind.Closure) cancelRisk += 0.2
            reasons += "${p.airport}: ${p.plain}"
        }
        var weather = 0.0
        for ((w, airport, moment) in listOf(Triple(around.departure, f.departure.airport, f.departure.best), Triple(around.arrival, f.arrival.airport, FlightClock.landing(f)))) {
            if (w == null) continue
            val ahead = Duration.between(now, moment)
            // What the station says now is about the next hours only; the forecast speaks for later.
            if (ahead < REPORT_HOLDS && w.severity > 0) {
                weather = max(weather, w.severity * 45)
                cancelRisk += w.severity * 0.05
                reasons += tr("%@ weather: %@.", airport.code, w.concerns.joinToString(", ").lowercase(Languages.locale))
            }
            if (ahead <= Duration.ofMinutes(90)) continue
            val then = w.taf?.let { Taf.read(it, now) }?.around(moment)?.takeIf { it.impact >= Taf.Impact.Moderate } ?: continue
            weather = max(weather, then.usualDelay)
            if (then.impact == Taf.Impact.Severe && then.likelihood == Taf.Likelihood.Expected) cancelRisk += 0.03
            reasons += tr("%@ forecast around %@: %@.", airport.code, Fmt.time(moment, airport.zone), then.phrase.lowercase(Languages.locale))
        }
        if (reasons.isEmpty()) reasons += if (leg != null) tr("No warning signs: your plane is due in with time to spare.") else tr("No warning signs in what the airports report. We don't know yet where your plane is.")

        val base = max(airline.toDouble(), waiting)
        // Part of what slows the airport is already in a late plane's times.
        val expected = base + (held + weather) * if (base > 0) 0.5 else 0.7
        cancelRisk = min(0.5, cancelRisk)
        val hoursOut = max(0.0, Duration.between(now, f.departure.scheduled).seconds / 3600.0)
        // The further out, the less today's picture says.
        val spread = 8 + 0.35 * expected + min(25.0, hoursOut * 1.5)
        fun under(minutes: Int) = normalCdf((minutes - expected) / spread)
        val shares = listOf(under(15), under(30) - under(15), under(60) - under(30), 1 - under(60))
        return DelayForecast(
            expectedMinutes = expected.roundToInt(),
            buckets = shares.map { it * (1 - cancelRisk) } + cancelRisk,
            reasons = reasons,
            confidence = if (leg == null) Confidence.Low else if (hoursOut < 4) Confidence.High else Confidence.Medium,
            computedAt = now,
        )
    }

    /** Abramowitz and Stegun 7.1.26, good to 1e-7. */
    private fun normalCdf(z: Double): Double {
        val x = abs(z) / sqrt(2.0)
        val t = 1 / (1 + 0.3275911 * x)
        val poly = t * (0.254829592 + t * (-0.284496736 + t * (1.421413741 + t * (-1.453152027 + t * 1.061405429))))
        val erf = 1 - poly * exp(-x * x)
        return if (z >= 0) (1 + erf) / 2 else (1 - erf) / 2
    }
}
