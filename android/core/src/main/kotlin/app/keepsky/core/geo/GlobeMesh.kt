package app.keepsky.core.geo

import app.keepsky.core.model.Coord
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The part of the globe in view as a net of triangles: rings around the middle of the view, out to the edge of the
 * globe or of the screen, so it is as fine for a city as for a hemisphere. [u] and [v] are the place on a picture of the
 * whole Earth, 0 to 1 across from the date line and 0 to 1 down from the north pole; [u] may run past either end.
 */
class GlobeMesh private constructor(val size: Int) {
    val x = FloatArray(size)
    val y = FloatArray(size)
    val u = FloatArray(size)
    val v = FloatArray(size)
    /** 0 in the night to 1 in full daylight. */
    val day = FloatArray(size)
    /** 1 in the middle, less towards the edge of the globe, where its light has the most air to cross. */
    val edge = FloatArray(size)

    companion object {
        const val RINGS = 34
        const val SPOKES = 72

        /** The same for every net: three corners for each triangle. */
        val triangles: IntArray = IntArray(RINGS * SPOKES * 6).also { t ->
            var n = 0
            for (ring in 0 until RINGS) for (spoke in 0 until SPOKES) {
                val a = ring * (SPOKES + 1) + spoke
                val b = a + SPOKES + 1
                for (corner in intArrayOf(a, a + 1, b, a + 1, b + 1, b)) t[n++] = corner
            }
        }

        fun of(view: GlobeView, sun: Coord): GlobeMesh {
            val mesh = GlobeMesh((RINGS + 1) * (SPOKES + 1))
            val center = view.camera.center
            val lat = GeoMath.rad(center.lat)
            val sight = minOf(view.sight * 1.02f, (PI / 2).toFloat()).toDouble()
            val wholeEdge = view.sight >= (PI / 2).toFloat() - 1e-3f
            // The seam lies on the line over the nearer pole. Behind that pole the longitude jumps by a whole turn, and
            // the first and the last spoke, which are the same line, each take one side of the jump.
            val north = center.lat >= 0
            val sunLat = GeoMath.rad(sun.lat)
            val sunLon = GeoMath.rad(sun.lon)
            var i = 0
            for (ring in 0..RINGS) {
                // Closer together towards the edge, where the globe turns away.
                val far = if (wholeEdge) sin(PI / 2 * ring / RINGS) * 0.35 + ring.toDouble() / RINGS * 0.65 else ring.toDouble() / RINGS
                val away = sight * far
                for (spoke in 0..SPOKES) {
                    val turn = 2 * PI * spoke / SPOKES + if (north) 0.0 else PI
                    val here = asin((sin(lat) * cos(away) + cos(lat) * sin(away) * cos(turn)).coerceIn(-1.0, 1.0))
                    val over = sin(turn) * sin(away) * cos(lat)
                    val along = cos(away) - sin(lat) * sin(here)
                    var east = atan2(over, along)
                    if (spoke == 0 || spoke == SPOKES) {
                        val behindPole = along < 0 && away > 1e-6
                        val first = if (north) PI else -PI
                        east = if (!behindPole) 0.0 else if (spoke == 0) first else -first
                    }
                    mesh.x[i] = view.middleX + (sin(away) * sin(turn)).toFloat() * view.radius
                    mesh.y[i] = view.middleY - (sin(away) * cos(turn)).toFloat() * view.radius
                    mesh.u[i] = ((center.lon + GeoMath.deg(east) + 180) / 360).toFloat()
                    mesh.v[i] = ((90 - GeoMath.deg(here)) / 180).toFloat()
                    val lon = GeoMath.rad(center.lon) + east
                    val height = sin(here) * sin(sunLat) + cos(here) * cos(sunLat) * cos(lon - sunLon)
                    mesh.day[i] = smooth((height + 0.16) / 0.30).toFloat()
                    mesh.edge[i] = if (wholeEdge) (0.42 + 0.58 * sqrt(cos(away).coerceAtLeast(0.0))).toFloat() else 1f
                    i++
                }
            }
            return mesh
        }

        private fun smooth(t: Double): Double = t.coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
    }
}
