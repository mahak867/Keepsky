package app.keepsky.core.friends

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Two people's distance as contrails wound around one Earth: a full turn is once around the equator. The same drawing
 * as the iPhone's and the web's (web/src/friends/Orbits.tsx), on a 640 by 330 canvas with the Earth in the middle.
 */
object CompareTrails {
    data class Dot(val x: Double, val y: Double)

    data class Bit(
        val from: Dot,
        val to: Dot,
        val width: Double,
        /** In front of the Earth, not behind it. */
        val isFront: Boolean,
        /** Which way a plane at [to] points, in degrees, 0 to the right. */
        val heading: Double,
    )

    /** Never empty, so there is always somewhere to put the plane. */
    data class Trail(val bits: List<Bit>) {
        val end: Dot get() = bits.last().to
        val endsInFront: Boolean get() = bits.last().isFront
    }

    const val WIDTH = 640.0
    const val HEIGHT = 330.0
    val centre = Dot(WIDTH / 2, HEIGHT / 2)
    const val EARTH = 88.0
    /** The whole drawing leans, the Earth inside it doesn't. */
    const val TILT = -11.0
    private const val INNER = 128.0
    private const val OUTER = 292.0
    private const val FLAT = 0.4
    private const val STEP = 3.0
    private const val TURN = 360.0
    /** More turns than this run into each other, so both trails are drawn shorter by the same share. */
    private const val MOST_TURNS = 24.0

    private fun point(degrees: Double, radius: Double): Dot {
        val a = degrees * PI / 180
        return Dot(centre.x + radius * cos(a), centre.y + radius * FLAT * sin(a))
    }

    private fun isFront(degrees: Double) = sin(degrees * PI / 180) >= 0

    private fun isHidden(degrees: Double, radius: Double): Boolean {
        val p = point(degrees, radius)
        return !isFront(degrees) && hypot(p.x - centre.x, p.y - centre.y) < EARTH + 14
    }

    /** Both trails start side by side, turned so neither plane ends behind the Earth. */
    fun make(laps: List<Double>): List<Trail> {
        val squeeze = min(1.0, MOST_TURNS / max(1.0, laps.maxOrNull() ?: 1.0))
        val turns = laps.map { max(0.0, it) * squeeze }
        val gap = min(46.0, (OUTER - INNER) / (max(1.0, turns.maxOrNull() ?: 1.0) + 0.5))
        fun radius(who: Int, degrees: Double) = INNER + who * gap / 2 + gap * degrees / TURN
        val start = (0 until 36).map { 150.0 + it * 10 }
            .firstOrNull { from -> turns.withIndex().none { (who, n) -> isHidden(from + n * TURN, radius(who, n * TURN)) } } ?: 150.0
        return turns.mapIndexed { who, n -> trail(max(4.0, n * TURN), start, min(5.0, gap * 0.34)) { radius(who, it) } }
    }

    private fun trail(whole: Double, start: Double, thick: Double, radius: (Double) -> Double): Trail {
        val bits = (0 until ceil(whole / STEP).toInt()).map { i ->
            val a = i * STEP
            val b = min(whole, a + STEP)
            val to = point(start + b, radius(b))
            val before = point(start + b - STEP, radius(b - STEP))
            Bit(
                from = point(start + a, radius(a)), to = to, width = 0.8 + (thick - 0.8) * (b / whole).pow(0.7), isFront = isFront(start + (a + b) / 2),
                heading = atan2(to.y - before.y, to.x - before.x) * 180 / PI,
            )
        }
        return Trail(bits)
    }
}
