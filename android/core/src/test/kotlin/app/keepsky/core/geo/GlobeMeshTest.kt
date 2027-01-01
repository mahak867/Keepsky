package app.keepsky.core.geo

import app.keepsky.core.model.Coord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

class GlobeMeshTest {
    private val sun = Coord(-23.0, 40.0)
    private fun view(lat: Double, lon: Double, zoom: Double) = GlobeView(GlobeCamera(Coord(lat, lon), zoom), 1000f, 1000f)

    /** Where the picture says a point is must be where the globe draws that place. */
    @Test fun everyPointIsWhereTheGlobeHasThatPlace() {
        for (lat in listOf(-85.0, -30.0, 0.0, 18.0, 62.0, 85.0)) for (lon in listOf(-179.0, 0.0, 77.0, 180.0)) for (zoom in listOf(0.92, 3.0, 14.0)) {
            val view = view(lat, lon, zoom)
            val mesh = GlobeMesh.of(view, sun)
            for (i in 0 until mesh.size) {
                val across = mesh.u[i] - floor(mesh.u[i])
                val spot = view.project(Coord(90 - mesh.v[i] * 180.0, across * 360.0 - 180))
                assertTrue("$lat $lon $zoom, point $i", hypot(spot.x - mesh.x[i], spot.y - mesh.y[i]) < 0.002f * view.radius + 0.5f)
            }
        }
    }

    /** A triangle that ran the long way round the Earth would smear half the picture across it. Next to a pole that can't be helped, and all is ice there. */
    @Test fun noTriangleRunsRoundTheEarth() {
        for (lat in listOf(-85.0, -52.0, -8.0, 0.0, 23.0, 51.0, 85.0)) for (zoom in listOf(0.92, 5.0)) {
            val mesh = GlobeMesh.of(view(lat, 179.0, zoom), sun)
            val t = GlobeMesh.triangles
            for (n in t.indices step 3) {
                val u = listOf(mesh.u[t[n]], mesh.u[t[n + 1]], mesh.u[t[n + 2]])
                val v = listOf(mesh.v[t[n]], mesh.v[t[n + 1]], mesh.v[t[n + 2]])
                if (v.min() > 0.06f && v.max() < 0.94f) assertTrue("$lat, triangle ${n / 3}: $u", u.max() - u.min() < 0.28f)
            }
        }
    }

    @Test fun itReachesTheEdgeAndFillsTheScreen() {
        val whole = view(20.0, 0.0, 0.92).let { it to GlobeMesh.of(it, sun) }
        assertEquals(whole.first.radius, whole.second.y.max() - 500f, 0.5f)
        val near = GlobeMesh.of(view(20.0, 0.0, 14.0), sun)
        assertTrue(near.x.min() <= 0f && near.x.max() >= 1000f && near.y.min() <= 0f && near.y.max() >= 1000f)
        assertTrue(near.edge.all { it == 1f })
    }

    @Test fun itIsLightUnderTheSunAndDarkOnTheOtherSide() {
        val day = GlobeMesh.of(view(-23.0, 40.0, 0.92), sun)
        val night = GlobeMesh.of(view(23.0, -140.0, 0.92), sun)
        assertEquals(1f, day.day[0], 1e-6f)
        assertEquals(0f, night.day[0], 1e-6f)
        assertTrue(abs(day.day.min()) < 0.6f)
    }
}
