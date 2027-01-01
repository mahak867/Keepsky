package app.keepsky.core.travel

import app.keepsky.core.data.AirportDatabase
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

/** Every pass here is made up, and drawn here. */
class PassPictureTest {
    private val pass = "M1DOE/JANE            EABC123 MAALHRBA 0036 226Y012A0025 100"
    private val other = "M1DOE/JOHN            EABC123 MAALHRBA 0036 226Y012B0026 100"

    private class Picture(val w: Int, val h: Int, val paper: Int = -1) { val pixels = IntArray(w * h) { paper } }

    private fun Picture.draw(text: String, format: BarcodeFormat, x0: Int, y0: Int, w: Int, h: Int, ink: Int = 0xFF101014.toInt(), sideways: Boolean = false): Picture {
        val m = MultiFormatWriter().encode(text, format, w, h, if (format == BarcodeFormat.PDF_417) mapOf(EncodeHintType.MARGIN to 4) else emptyMap<EncodeHintType, Any>())
        for (y in 0 until m.height) for (x in 0 until m.width) if (m.get(x, y)) pixels[if (sideways) (y0 + x) * this.w + x0 + m.height - 1 - y else (y0 + y) * this.w + x0 + x] = ink
        return this
    }
    private fun Picture.noisy(seed: Int = 1): Picture = also { val r = Random(seed); for (i in pixels.indices) { val n = r.nextInt(-28, 28); val v = ((pixels[i] and 255) + n).coerceIn(0, 255); pixels[i] = 255 shl 24 or (v shl 16) or (v shl 8) or v } }
    private fun read(p: Picture) = PassPicture.read(p.pixels, p.w, p.h)

    @Test fun `reads the codes airlines print`() {
        assertEquals(listOf(pass), read(Picture(1000, 1400).draw(pass, BarcodeFormat.PDF_417, 120, 500, 700, 220).noisy()))
        assertEquals(listOf(pass), read(Picture(800, 800).draw(pass, BarcodeFormat.AZTEC, 250, 300, 300, 300).noisy()))
        assertEquals(listOf(pass), read(Picture(800, 800).draw(pass, BarcodeFormat.QR_CODE, 250, 300, 300, 300)))
    }

    @Test fun `a sideways photo and a dark screen are fine`() {
        assertEquals(listOf(pass), read(Picture(1000, 1400).draw(pass, BarcodeFormat.PDF_417, 300, 200, 800, 240, sideways = true)))
        assertEquals(listOf(pass), read(Picture(700, 700, paper = 0xFF15151A.toInt()).draw(pass, BarcodeFormat.QR_CODE, 150, 150, 400, 400, ink = 0xFFF2F2F2.toInt())))
    }

    @Test fun `two passes on a page are two, another code is none`() {
        val page = Picture(1000, 1400).draw(pass, BarcodeFormat.QR_CODE, 100, 100, 400, 400).draw(other, BarcodeFormat.QR_CODE, 100, 900, 400, 400)
        assertEquals(setOf(pass, other), read(page).toSet())
        assertTrue(read(Picture(600, 600).draw("https://example.com/menu", BarcodeFormat.QR_CODE, 100, 100, 400, 400)).isEmpty())
        assertTrue(read(Picture(900, 900).noisy()).isEmpty())
        assertTrue(PassPicture.read(IntArray(10), 100, 100).isEmpty())
    }

    @Test fun `asked for any code, a sync key and a friend's link are read from a screen`() {
        val key = app.keepsky.core.server.SyncKey.make().text
        val p = Picture(900, 1200).draw(key, BarcodeFormat.QR_CODE, 200, 300, 500, 500).noisy()
        assertTrue(read(p).isEmpty())
        assertEquals(listOf(key), PassPicture.read(p.pixels, p.w, p.h) { true })
        val link = Picture(900, 900).draw("https://keepsky.mahakf.xyz/f/ABCD-2345", BarcodeFormat.QR_CODE, 200, 200, 450, 450)
        assertEquals("ABCD2345", app.keepsky.core.friends.FriendRules.readCode(PassPicture.read(link.pixels, link.w, link.h) { true }.single())?.filter(Char::isLetterOrDigit))
    }

    @Test fun `passes become flights to look at, and the words around them count only without one`() {
        val day = LocalDate.of(2026, 8, 1)
        val both = Import.read(SharedText("Your trip BA 117 LHR to JFK, 14 March", "pass.pdf", passes = listOf(pass, other)), AirportDatabase.shared.value, day)
        assertEquals(listOf("12A", "12B"), both.map { it.seat })
        assertEquals("MAA" to "LHR", both[0].from!!.code to both[0].to!!.code)
        assertEquals("BA 117", Import.read(SharedText("Your trip BA 117 LHR to JFK, 14 March", passes = listOf("M1broken")), AirportDatabase.shared.value, day).single().number)
    }
}
