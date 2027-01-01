package app.keepsky.core.travel

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.model.Coord
import app.keepsky.core.geo.SunMath
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToInt

/** Day or night where you land, and the next time that changes. */
object Daylight {
    /** The sun's upper edge on the horizon, with the air bending its light. */
    private const val EDGE = -0.833
    private val STEP: Duration = Duration.ofMinutes(2)

    fun isLight(at: Coord, time: Instant): Boolean = SunMath.elevation(at, time) > EDGE

    /** The next sunrise or sunset after [time], good to two minutes. Null where the sun stays up, or down, for a day and a half. */
    fun next(at: Coord, time: Instant, rising: Boolean): Instant? {
        var t = time
        var before = SunMath.elevation(at, t)
        repeat(36 * 30) {
            t += STEP
            val e = SunMath.elevation(at, t)
            if (rising && before < EDGE && e >= EDGE || !rising && before > EDGE && e <= EDGE) return t
            before = e
        }
        return null
    }
}

/** What a typical flight of this length puts in the air, for each person on board. An estimate. */
object Emissions {
    fun kgCo2(km: Double, cabin: String?): Double {
        val perKm = if (km < 1500) 0.133 else if (km < 4000) 0.102 else 0.093
        val room = cabin.orEmpty().lowercase()
        return km * perKm * when { "first" in room -> 4.0; "business" in room -> 2.9; "premium" in room -> 1.5; else -> 1.0 }
    }
}

/** How far the clock moves, and what helps with it. */
data class JetLag(val shiftHours: Double, val direction: String, val recoveryDays: Int, val tips: List<String>) {
    companion object {
        fun of(f: Flight): JetLag {
            fun offset(at: Instant, zone: java.time.ZoneId) = zone.rules.getOffset(at).totalSeconds
            var shift = (offset(f.arrival.best, f.arrival.airport.zone) - offset(f.departure.best, f.departure.airport.zone)) / 3600.0
            // The body takes the shorter way round: 18 hours east is 6 hours west.
            if (shift > 12) shift -= 24 else if (shift < -12) shift += 24
            val east = shift > 0
            val size = abs(shift)
            val way = if (size < 0.5) tr("No change") else if (east) tr("East") else tr("West")
            if (size < 3) return JetLag(shift, way, if (size < 0.5) 0 else 1, listOf(tr("Under 3 hours of change. Most people feel normal within a day.")))
            val lands = f.arrival.best.atZone(f.arrival.airport.zone).hour
            return JetLag(
                shift, way, maxOf(1, (if (east) size else size / 1.5).roundToInt()),
                listOfNotNull(
                    if (east) tr("For 3 days before, go to bed and wake up 1 hour earlier each day.") else tr("For 3 days before, go to bed and wake up 1 hour later each day."),
                    if (east) tr("After landing, get bright light in the morning and avoid it after about 6 pm local time.") else tr("After landing, get light in the late afternoon and stay up until local bedtime."),
                    when {
                        lands in 5..11 -> tr("You land in the morning. Sleep in the second half of the flight and avoid a long nap on arrival.")
                        lands >= 20 || lands < 2 -> tr("You land in the evening. Stay awake for most of the flight so you can sleep on arrival.")
                        else -> null
                    },
                    tr("Keep caffeine to the local morning and drink water through the flight."),
                ),
            )
        }
    }
}

/** Gate to gate as it looks now, from the airline's times, our own delay forecast and the usual minutes on the taxiway. */
data class ArrivalForecast(val out: Instant, val takeoff: Instant, val landing: Instant, val gate: Instant, val lateMinutes: Int) {
    val taxiOut: Duration get() = Duration.between(out, takeoff)
    val air: Duration get() = Duration.between(takeoff, landing)
    val taxiIn: Duration get() = Duration.between(landing, gate)

    companion object {
        private val TAXI_OUT: Duration = Duration.ofMinutes(16)
        private val TAXI_IN: Duration = Duration.ofMinutes(8)
        private val SHORTEST: Duration = Duration.ofMinutes(10)

        fun of(f: Flight, now: Instant): ArrivalForecast {
            fun of(out: Instant, takeoff: Instant, landing: Instant, gate: Instant) =
                ArrivalForecast(out, takeoff, landing, gate, (Duration.between(f.arrival.scheduled, gate).seconds / 60.0).roundToInt())
            val takeoff = FlightClock.takeoff(f)
            val landing = FlightClock.landing(f)
            if (FlightClock.phase(f, now).hasDeparted) return of(f.departure.best, takeoff, landing, f.arrival.best)
            // At the gate, the later of the airline's word and our forecast.
            val out = maxOf(f.departure.best, f.departure.scheduled + Duration.ofMinutes(f.forecast?.expectedMinutes?.toLong() ?: 0))
            val flown = Duration.between(takeoff, landing)
            val air = if (flown > SHORTEST) flown else maxOf(SHORTEST, Duration.between(f.departure.scheduled, f.arrival.scheduled) - TAXI_OUT - TAXI_IN)
            val off = out + TAXI_OUT
            return of(out, off, off + air, off + air + TAXI_IN)
        }
    }
}
