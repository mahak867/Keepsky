package app.keepsky.core.plane

import app.keepsky.core.model.Aircraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaneTest {
    private fun type(model: String?, code: String? = null) = PlaneShape.typeOf(Aircraft(model = model, typeCode = code))

    @Test
    fun `only a type with a model of its own is shown`() {
        assertEquals("B789", type("Boeing 787-9"))
        assertEquals("A20N", type("Airbus A320 NEO"))
        assertEquals("A320", type("Airbus A320"))
        assertEquals("B738", type("Boeing 737-800 (winglets)"))
        assertEquals("E75L", type("Embraer 175"))
        assertEquals("E75L", type(null, "E75S"))
        assertEquals("A359", type("Airbus A350-900", "A359"))
        for (other in listOf("Airbus A380-800", "Airbus A330-300", "Boeing 777-200", "Boeing 747-8", "ATR 42", "Airbus A220-300", "", null)) assertNull("$other", type(other))
        // The code is surer than the words.
        assertNull(type("Boeing 787-9", "A388"))
        assertNull(PlaneShape.typeOf(null))
    }

    @Test
    fun `every model can be read and is whole`() {
        for (t in PlaneShape.types) {
            val s = PlaneShape.read(t)
            assertNotNull(t, s)
            assertEquals(t, s!!.triangles * 3, s.corners.size)
            assertTrue(t, s.corners.all { it < s.points.size / 3 })
            assertTrue("$t has a tail to colour", s.stuff.any { it.livery })
            assertTrue(t, s.stuff.all { it.picture < s.pictures.size })
            val wide = s.points.filterIndexed { i, _ -> i % 3 == 0 }.let { it.max() - it.min() }
            assertTrue("$t is $wide m long", wide in 26f..80f)
        }
        assertNull(PlaneShape.read("../airports"))
    }

    @Test
    fun `the plane stands in the middle with its tail in the airline's colour, and is all in view however it is turned`() {
        val w = 160; val h = 100
        val out = IntArray(w * h)
        val s = PlaneShape.read("B789")!!
        val red = PlaneStudio(s, s.pictures.map { null }, 0xFF0000, dark = true)
        fun reds() = out.count { (it shr 16 and 255) > 90 && (it shr 8 and 255) < 70 }
        fun bright(at: Int) = (out[at] shr 8 and 255) > 110
        for (tip in listOf(3f, 13f, 35f, 60f)) for (turn in 0 until 360 step 30) {
            assertTrue(red.draw(w, h, turn.toFloat(), tip, out))
            assertTrue("no plane at $turn, $tip", (0 until w * h).count(::bright) > 150)
            val edge = (0 until w).any { bright(it) || bright((h - 1) * w + it) } || (0 until h).any { bright(it * w) || bright(it * w + w - 1) }
            assertFalse("cut off at $turn, $tip", edge)
            assertTrue(out.all { it ushr 24 == 255 })
        }
        red.draw(w, h, 38f, 13f, out)
        assertTrue("${reds()} red", reds() > 20)
        assertFalse("It goes on although nobody wants it", red.draw(w, h, 38f, 13f, out) { false })
    }

    @Test
    fun `an airline's colour is its own, or always the same one`() {
        assertEquals(0xC8102E, PlaneStudio.tail("ai"))
        assertEquals(PlaneStudio.tail("XX"), PlaneStudio.tail(" xx "))
    }
}
