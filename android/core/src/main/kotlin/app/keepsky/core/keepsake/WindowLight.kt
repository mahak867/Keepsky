package app.keepsky.core.keepsake

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.geo.SunMath
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.max

/** What the plane window shows, from where the sun stands. The iPhone's rules (WindowLight in CabinWindow.swift). */
data class WindowLight(
    /** The sky underneath, the one fading in over it, and how far that has come (0 to 1). */
    val under: Sky,
    val over: Sky,
    val mix: Double,
    /** How much low sun falls on the window's surround, 0 to 1. */
    val glow: Double,
    val words: Words,
) {
    enum class Sky { Night, Dusk, Sun, Day }
    enum class Words { Daylight, Sunrise, Sunset, FirstLight, Twilight, Night }

    val label: String
        get() = when (words) {
            Words.Daylight -> tr("Daylight")
            Words.Sunrise -> tr("Sunrise")
            Words.Sunset -> tr("Sunset")
            Words.FirstLight -> tr("First light")
            Words.Twilight -> tr("Twilight")
            Words.Night -> tr("Night")
        }

    companion object {
        /** Sun heights, in degrees, at which each picture is the whole view. */
        private val stops = listOf(-14.0 to Sky.Night, -5.0 to Sky.Dusk, 2.0 to Sky.Sun, 16.0 to Sky.Day)

        fun of(sun: Double, rising: Boolean): WindowLight {
            val glow = max(0.0, 1 - abs(sun - 3) / 9)
            val words = when {
                sun > 6 -> Words.Daylight
                sun > -1 -> if (rising) Words.Sunrise else Words.Sunset
                sun > -8 -> if (rising) Words.FirstLight else Words.Twilight
                else -> Words.Night
            }
            val next = stops.indexOfFirst { sun < it.first }
            return when (next) {
                0 -> WindowLight(Sky.Night, Sky.Night, 0.0, glow, words)
                -1 -> WindowLight(Sky.Day, Sky.Day, 0.0, glow, words)
                else -> {
                    val (low, under) = stops[next - 1]
                    val (high, over) = stops[next]
                    WindowLight(under, over, (sun - low) / (high - low), glow, words)
                }
            }
        }

        /** Now for a flight in the air, otherwise just after takeoff or at landing. */
        fun of(f: Flight, now: Instant): WindowLight {
            val (place, at) = when (FlightClock.phase(f, now)) {
                FlightPhase.EnRoute -> FlightClock.position(f, now).coord to now
                FlightPhase.Landed, FlightPhase.Arrived, FlightPhase.Diverted -> (f.divertedTo ?: f.arrival.airport).coord to FlightClock.landing(f)
                else -> f.departure.airport.coord to FlightClock.takeoff(f)
            }
            val sun = SunMath.elevation(place, at)
            return of(sun, rising = SunMath.elevation(place, at + Duration.ofMinutes(10)) > sun)
        }
    }
}
