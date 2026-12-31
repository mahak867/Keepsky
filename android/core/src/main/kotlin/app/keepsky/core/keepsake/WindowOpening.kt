package app.keepsky.core.keepsake

import kotlin.math.abs

/**
 * How a flight opens, moment by moment, with the iPhone's timings (FlightOpening.swift): the mark comes in over the
 * list, the page takes over from it, the mark grows into the window, and its face goes up like a blind.
 * Times are in seconds, shares run from 0 to 1.
 */
object WindowOpening {
    /** The mark's part, over the list. The page opens when it is over. */
    const val MARK = 0.34
    /** The page's part, from its first frame. */
    const val PAGE = 0.86
    /** How long the mark waits for the page at most. */
    const val PATIENCE = 0.9
    /** The list pales this far behind the mark, and the flight comes up from the same: neither is ever blank. */
    const val VEIL = 0.68

    private const val GROWS_AT = 0.04
    private const val GROWS_FOR = 0.38
    private const val LIFTS_AT = 0.44
    private const val LIFTS_FOR = 0.42

    private val markCurve = Curve(0.16, 1.0, 0.3, 1.0)
    private val growCurve = Curve(0.65, 0.0, 0.2, 1.0)
    private val liftCurve = Curve(0.3, 0.0, 0.15, 1.0)
    private val veilCurve = Curve(0.42, 0.0, 1.0, 1.0)

    /** How far the mark has come in. */
    fun mark(t: Double): Double = markCurve.at(t / 0.33)
    fun veil(t: Double): Double = veilCurve.at((t - 0.04) / 0.28) * VEIL

    /** From the mark (0) to the window in its place, its blind down (1). */
    fun grown(t: Double): Double = growCurve.at((t - GROWS_AT) / GROWS_FOR)
    /** How far the blind is up. */
    fun lifted(t: Double): Double = liftCurve.at((t - LIFTS_AT) / LIFTS_FOR)
    /** The same curve for the blind when a person pulls it. */
    const val BLIND = LIFTS_FOR

    /** What the details, the sky and the buttons show of themselves while the window grows. */
    fun details(t: Double): Double = 1 - VEIL + VEIL * grown(t)
}

/** A cubic Bézier over time, as CSS and SwiftUI write them. */
class Curve(private val x1: Double, private val y1: Double, private val x2: Double, private val y2: Double) {
    fun at(time: Double): Double {
        val t = time.coerceIn(0.0, 1.0)
        if (t == 0.0 || t == 1.0) return t
        var low = 0.0
        var high = 1.0
        var u = t
        for (i in 0 until 40) {
            val x = bezier(u, x1, x2)
            if (abs(x - t) < 1e-6) break
            if (x < t) low = u else high = u
            u = (low + high) / 2
        }
        return bezier(u, y1, y2)
    }

    private fun bezier(u: Double, a: Double, b: Double) = 3 * (1 - u) * (1 - u) * u * a + 3 * (1 - u) * u * u * b + u * u * u
}
