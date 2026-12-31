package app.keepsky.core.travel

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.geo.SunMath
import app.keepsky.core.geo.distanceKm
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Coord
import app.keepsky.core.model.Flight
import java.time.Duration
import java.time.Instant
import kotlin.math.min
import kotlin.math.roundToInt

/** Which side of the plane the sun is on, along the great circle route. Seat letter A is the left-hand window on every airliner. */
object SunSide {
    enum class Side { Left, Right }

    /** [side] is where the sun sits then; null when it is ahead of or behind the plane. */
    data class Event(val sunrise: Boolean, val at: Instant, val side: Side?)

    data class Plan(
        val leftMinutes: Int,
        val rightMinutes: Int,
        /** Ahead, behind or nearly overhead, so neither window gets much of it. */
        val otherMinutes: Int,
        val darkMinutes: Int,
        val events: List<Event>,
    ) {
        val sunnyMinutes: Int get() = leftMinutes + rightMinutes + otherMinutes

        /** The side with at least 60% of the sun from the side, when there are 20 minutes of it or more. */
        val mainSide: Side?
            get() {
                val sideOn = leftMinutes + rightMinutes
                return if (sideOn < 20) null else if (leftMinutes >= 0.6 * sideOn) Side.Left else if (rightMinutes >= 0.6 * sideOn) Side.Right else null
            }

        val headline: String
            get() = when {
                sunnyMinutes == 0 -> tr("The sun is down for the whole flight")
                mainSide == Side.Left -> tr("Sun mostly on the left side")
                mainSide == Side.Right -> tr("Sun mostly on the right side")
                leftMinutes + rightMinutes < 20 -> tr("The sun stays mostly ahead of or behind the plane")
                else -> tr("Sun on both sides")
            }
    }

    /** The sun's direction from the nose, -180 to 180: below zero is left. */
    fun relativeBearing(sunAzimuth: Double, heading: Double): Double {
        val r = (sunAzimuth - heading).mod(360.0)
        return if (r > 180) r - 360 else r
    }

    /** Left or right when the sun is at least 20 degrees off the nose and the tail. */
    fun side(relative: Double): Side? = if (relative in 20.0..160.0) Side.Right else if (relative in -160.0..-20.0) Side.Left else null

    fun plan(f: Flight): Plan = plan(f.departure.airport.coord, f.arrival.airport.coord, FlightClock.takeoff(f), FlightClock.landing(f))

    fun plan(from: Coord, to: Coord, takeoff: Instant, landing: Instant, step: Duration = Duration.ofMinutes(5)): Plan {
        val total = Duration.between(takeoff, landing).seconds.toDouble()
        if (total <= 0 || GeoMath.distanceKm(from, to) <= 1) return Plan(0, 0, 0, 0, emptyList())
        var left = 0.0
        var right = 0.0
        var other = 0.0
        var dark = 0.0
        val events = mutableListOf<Event>()
        var wasUp: Boolean? = null
        var t = 0.0
        while (t < total) {
            val dt = min(step.seconds.toDouble(), total - t)
            val middle = t + dt / 2
            val share = middle / total
            val spot = GeoMath.interpolate(from, to, share)
            val heading = if (share < 0.99) GeoMath.bearing(spot, GeoMath.interpolate(from, to, min(1.0, share + 0.01)))
            else GeoMath.bearing(GeoMath.interpolate(from, to, 0.98), to)
            val at = takeoff.plusSeconds(middle.toLong())
            val height = SunMath.elevation(spot, at)
            val up = height > -0.833
            val side = side(relativeBearing(GeoMath.bearing(spot, SunMath.subsolarPoint(at)), heading))
            when {
                !up -> dark += dt
                height > 75 || side == null -> other += dt
                side == Side.Left -> left += dt
                else -> right += dt
            }
            if (wasUp != null && wasUp != up) events += Event(up, at, side)
            wasUp = up
            t += dt
        }
        fun minutes(s: Double) = (s / 60).roundToInt()
        return Plan(minutes(left), minutes(right), minutes(other), minutes(dark), events)
    }

    // Seats

    private fun letter(seat: String?): Char? = seat?.trim()?.uppercase()?.lastOrNull()?.takeIf { it.isLetter() }

    /** Which half of the cabin a seat is in. On a wide plane D to G are the middle block and have no side. */
    fun seatSide(seat: String?, wide: Boolean): Side? {
        val l = letter(seat) ?: return null
        return if (l in "ABC") Side.Left else if (l in (if (wide) "HJKL" else "DEFGHJKL")) Side.Right else null
    }

    /** By the usual lettering: A, and F on a narrow plane (K or L where airlines skip letters) or K or L on a wide one. */
    fun isWindow(seat: String?, wide: Boolean): Boolean = letter(seat)?.let { it == 'A' || it in (if (wide) "KL" else "FKL") } == true

    /** As the aircraft says, or, before there is one, on routes long enough to need one. */
    fun isWide(f: Flight): Boolean = f.aircraft?.takeIf { it.model != null }?.isWidebody ?: (f.distanceKm > 4500)

    // Words

    fun eventText(e: Event, takeoff: Instant): String {
        val after = Fmt.duration(maxOf(Duration.ZERO, Duration.between(takeoff, e.at)))
        return when (e.side) {
            Side.Left -> if (e.sunrise) tr("Sunrise about %@ after takeoff, on the left", after) else tr("Sunset about %@ after takeoff, on the left", after)
            Side.Right -> if (e.sunrise) tr("Sunrise about %@ after takeoff, on the right", after) else tr("Sunset about %@ after takeoff, on the right", after)
            null -> if (e.sunrise) tr("Sunrise about %@ after takeoff", after) else tr("Sunset about %@ after takeoff", after)
        }
    }

    /** What your seat means for the sun. Null without a window seat, or when the sun is down all the way. */
    fun seatText(f: Flight, plan: Plan): String? {
        val seat = f.seat?.takeIf { it.isNotEmpty() && plan.sunnyMinutes > 0 } ?: return null
        val wide = isWide(f)
        val side = seatSide(seat, wide)?.takeIf { isWindow(seat, wide) } ?: return null
        val left = side == Side.Left
        return when (plan.mainSide) {
            null -> if (left) tr("Seat %@ is a window on the left.", seat) else tr("Seat %@ is a window on the right.", seat)
            side -> if (left) tr("Seat %@ is a window on the left, the sunny side. Keep the blind handy.", seat) else tr("Seat %@ is a window on the right, the sunny side. Keep the blind handy.", seat)
            else -> if (left) tr("Seat %@ is a window on the left, the shady side.", seat) else tr("Seat %@ is a window on the right, the shady side.", seat)
        }
    }
}
