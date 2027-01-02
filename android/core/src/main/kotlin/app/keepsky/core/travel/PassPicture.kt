package app.keepsky.core.travel

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.GenericMultipleBarcodeReader

/** Finds the barcodes of boarding passes in a picture: a photo of the paper, a screenshot, a page of a PDF. Nothing leaves the phone. */
object PassPicture {
    /** The longest side worth looking at. More only takes longer. */
    const val SIDE = 2400

    private val hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.PDF_417, BarcodeFormat.AZTEC, BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX),
        DecodeHintType.TRY_HARDER to true,
    )

    /** What the codes say that are [wanted], boarding passes unless asked otherwise. Each once; empty when there is none. [pixels] are opaque ARGB, row by row. */
    fun read(pixels: IntArray, width: Int, height: Int, wanted: (String) -> Boolean = { SharedText(it).kind == SharedText.Kind.BoardingPass }): List<String> {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return emptyList()
        var w = width
        var h = height
        var at = pixels
        // Small codes need every pixel, blurred ones are found better in a smaller picture.
        repeat(3) { smaller ->
            if (smaller > 0) { at = half(at, w, h); w /= 2; h /= 2 }
            if (minOf(w, h) < 60) return emptyList()
            // The long code is only read along its rows, so a sideways picture is turned. The reader sees upside down by itself.
            for (turned in listOf(false, true)) {
                val found = look(if (turned) RGBLuminanceSource(h, w, turn(at, w, h)) else RGBLuminanceSource(w, h, at), wanted)
                if (found.isNotEmpty()) return found
            }
        }
        return emptyList()
    }

    private fun look(source: LuminanceSource, wanted: (String) -> Boolean): List<String> {
        for (picture in listOf(HybridBinarizer(source), GlobalHistogramBinarizer(source), HybridBinarizer(source.invert()))) {
            val found = try {
                GenericMultipleBarcodeReader(MultiFormatReader().apply { setHints(hints) }).decodeMultiple(BinaryBitmap(picture), hints).mapNotNull { it.text }
            } catch (_: ReaderException) {
                continue
            } catch (_: RuntimeException) {
                // Some damaged codes make the library trip over its own sums.
                continue
            }
            found.map { it.trim('\r', '\n', '\t') }.filter(wanted).distinct().take(MOST).ifEmpty { null }?.let { return it }
        }
        return emptyList()
    }

    private fun turn(from: IntArray, w: Int, h: Int) = IntArray(w * h).also { to -> for (y in 0 until h) for (x in 0 until w) to[x * h + (h - 1 - y)] = from[y * w + x] }

    private fun half(from: IntArray, w: Int, h: Int): IntArray {
        val nw = w / 2
        return IntArray(nw * (h / 2)) { i ->
            val a = i / nw * 2 * w + i % nw * 2
            fun mean(shift: Int) = ((from[a] shr shift and 255) + (from[a + 1] shr shift and 255) + (from[a + w] shr shift and 255) + (from[a + w + 1] shr shift and 255)) / 4
            255 shl 24 or (mean(16) shl 16) or (mean(8) shl 8) or mean(0)
        }
    }

    private const val MOST = 20
}
