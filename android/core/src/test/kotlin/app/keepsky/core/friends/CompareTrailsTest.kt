package app.keepsky.core.friends

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.hypot

class CompareTrailsTest {
    private fun fromMiddle(d: CompareTrails.Dot) = hypot(d.x - CompareTrails.centre.x, d.y - CompareTrails.centre.y)

    @Test fun `one lap is one turn, and ends further out`() {
        val trail = CompareTrails.make(listOf(1.0, 0.0)).first()
        assertEquals(120, trail.bits.size)
        val c = CompareTrails.centre
        val a = trail.bits.first().from
        assertEquals(atan2(a.y - c.y, a.x - c.x), atan2(trail.end.y - c.y, trail.end.x - c.x), 0.001)
        assertTrue(fromMiddle(trail.end) > fromMiddle(a))
    }

    @Test fun `stays on the canvas and keeps both planes in sight`() {
        for (laps in listOf(listOf(0.0, 0.0), listOf(0.02, 3.0), listOf(1.5, 2.1), listOf(12.0, 7.3), listOf(900.0, 30.0))) for (trail in CompareTrails.make(laps)) {
            assertTrue(trail.bits.size in 1..2_880)
            for (b in trail.bits) assertTrue("$laps", b.to.x in 0.0..CompareTrails.WIDTH && b.to.y in 0.0..CompareTrails.HEIGHT)
            assertTrue("$laps", trail.endsInFront || fromMiddle(trail.end) > CompareTrails.EARTH)
        }
    }

    @Test fun `the plane points along the trail`() {
        val bits = CompareTrails.make(listOf(1.0)).single().bits
        val last = bits.last()
        assertEquals(Math.toDegrees(atan2(last.to.y - last.from.y, last.to.x - last.from.x)), last.heading, 0.01)
    }
}
