package app.keepsky.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import androidx.annotation.RequiresExtension
import app.keepsky.core.travel.PassPicture
import app.keepsky.core.travel.SharedText
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** Reads boarding passes out of pictures and PDFs, on the phone. The phone's own PDF reader does the work, so no file is kept and nothing is sent. */
internal class PassFiles(private val context: Context) {
    private fun Bitmap.passes(codes: Boolean = false): List<String> = IntArray(width * height).let {
        getPixels(it, 0, width, 0, 0, width, height)
        if (codes) PassPicture.read(it, width, height) { text -> text.isNotBlank() } else PassPicture.read(it, width, height)
    }

    /** Null when it is no picture this phone can open. With [codes], every kind of code counts, not only boarding passes. */
    fun picture(bytes: ByteArray, name: String?, codes: Boolean = false): SharedText? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val long = max(bounds.outWidth, bounds.outHeight)
        if (minOf(bounds.outWidth, bounds.outHeight) <= 0) return null
        var step = 1
        while (long / (step * 2) >= PassPicture.SIDE) step *= 2
        val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = step }) ?: return null
        val scale = PassPicture.SIDE.toFloat() / max(image.width, image.height)
        val fit = if (scale >= 1f) image else Bitmap.createScaledBitmap(image, (image.width * scale).roundToInt(), (image.height * scale).roundToInt(), true).also { image.recycle() }
        return SharedText("", name, passes = fit.passes(codes)).also { fit.recycle() }
    }

    /** The text of its pages and the passes on them. Null when it can't be opened, a password included. */
    fun pdf(bytes: ByteArray, name: String?): SharedText? {
        val file = File.createTempFile("pass", ".pdf", context.cacheDir)
        return try {
            file.writeBytes(bytes)
            fun open() = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val text = StringBuilder()
            val passes = LinkedHashSet<String>()
            PdfRenderer(open()).use { pdf ->
                for (i in 0 until minOf(pdf.pageCount, MOST_PAGES)) pdf.openPage(i).use { page ->
                    val scale = PAGE_SIDE / max(page.width, page.height).coerceAtLeast(1)
                    val image = Bitmap.createBitmap((page.width * scale).roundToInt().coerceAtLeast(1), (page.height * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    image.eraseColor(Color.WHITE)
                    page.render(image, null, Matrix().apply { setScale(scale, scale) }, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    passes += image.passes()
                    image.recycle()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) page.textContents.forEach { text.append(it.text).append('\n') }
                }
            }
            if (Build.VERSION.SDK_INT in Build.VERSION_CODES.S..Build.VERSION_CODES.UPSIDE_DOWN_CAKE && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13) text.append(olderText(open()))
            SharedText(text.toString(), name, passes = passes.toList()).takeIf { text.isNotBlank() || passes.isNotEmpty() }
        } finally {
            file.delete()
        }
    }

    /** From Android 12 on, the phone's system updates bring the same reader that Android 15 has built in. */
    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private fun olderText(file: ParcelFileDescriptor): String = PdfRendererPreV(file).use { pdf ->
        (0 until minOf(pdf.pageCount, MOST_PAGES)).joinToString("\n") { i -> pdf.openPage(i).use { page -> page.textContents.joinToString("\n") { it.text } } }
    }

    companion object {
        private const val MOST_PAGES = 12
        private const val PAGE_SIDE = 2000f

        fun isPdf(bytes: ByteArray) = bytes.size > 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() && bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte()
    }
}
