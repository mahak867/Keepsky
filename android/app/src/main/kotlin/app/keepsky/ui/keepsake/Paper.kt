package app.keepsky.ui.keepsake

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import app.keepsky.core.i18n.Languages
import app.keepsky.ui.theme.LocalDisplayFont
import kotlin.math.max

// Keepsakes are pictures. Each has one function that draws it, used both on the screen and for the picture that is
// shared, so the two can't differ. Sizes are in units of the picture's own, not the phone's.

/** Letters at the size asked for, whatever text size the phone is set to. One of these serves one thread at a time. */
class Letters(private val resolver: FontFamily.Resolver, val display: FontFamily) {
    val measurer = TextMeasurer(resolver, Density(1f), LayoutDirection.Ltr, 96)
    /** For drawing that thinks in the phone's own sizes, such as the globe's. */
    fun at(density: Float) = TextMeasurer(resolver, Density(density), LayoutDirection.Ltr, 32)
}

@Composable
fun rememberLetters(): Letters {
    val resolver = LocalFontFamilyResolver.current
    val display = LocalDisplayFont.current
    return remember(resolver, display) { Letters(resolver, display) }
}

/** Draws on [scope] with [k] pixels to a unit. */
class Paper(val scope: DrawScope, val letters: Letters, val k: Float) {
    val width: Float get() = scope.size.width / k
    val height: Float get() = scope.size.height / k

    fun at(x: Float, y: Float) = Offset(x * k, y * k)
    fun box(w: Float, h: Float) = Size(w * k, h * k)

    private fun layout(words: String, size: Float, color: Color, plain: Boolean, tracking: Float, struck: Boolean, lines: Int, room: Float, align: TextAlign): TextLayoutResult {
        val style = TextStyle(
            color = color, fontSize = (size * k).sp, fontFamily = if (plain) FontFamily.Default else letters.display, fontWeight = if (plain) FontWeight.Medium else FontWeight.ExtraBold,
            letterSpacing = (if (Languages.now.language.spacesLetters) tracking * k else 0f).sp, textDecoration = if (struck) TextDecoration.LineThrough else null, textAlign = align,
        )
        val width = if (room.isFinite()) max(1, (room * k).toInt()) else Constraints.Infinity
        return letters.measurer.measure(words, style, TextOverflow.Ellipsis, softWrap = lines > 1, maxLines = lines, constraints = Constraints(maxWidth = width))
    }

    /** How wide [words] are at [size]. */
    fun wide(words: String, size: Float, plain: Boolean = false, tracking: Float = 0f): Float =
        layout(words, size, Color.Black, plain, tracking, false, 1, Float.POSITIVE_INFINITY, TextAlign.Left).size.width / k

    /** The size at which [words] fill [room], [most] at the top. */
    fun filling(words: String, room: Float, most: Float): Float = minOf(most, 100f * room / max(1f, wide(words, 100f)))

    /**
     * One line with its foot at [y]. Words that are too long get smaller letters, down to [least] of the size, and are
     * cut short only after that. With [end] they finish at [x], with [middle] they are centred on it. Gives their width.
     */
    fun line(
        words: String, x: Float, y: Float, size: Float, color: Color, room: Float = Float.POSITIVE_INFINITY, plain: Boolean = false, end: Boolean = false, middle: Boolean = false,
        tracking: Float = 0f, struck: Boolean = false, least: Float = 0.6f, alpha: Float = 1f,
    ): Float {
        if (words.isEmpty()) return 0f
        var fitted = size
        var laid = layout(words, size, color, plain, tracking, struck, 1, Float.POSITIVE_INFINITY, TextAlign.Left)
        if (laid.size.width / k > room) {
            fitted = max(size * least, size * room / (laid.size.width / k) * 0.995f)
            laid = layout(words, fitted, color, plain, tracking * fitted / size, struck, 1, room, TextAlign.Left)
        }
        val w = laid.size.width / k
        val left = if (end) x - w else if (middle) x - w / 2 else x
        scope.drawText(laid, topLeft = Offset(left * k, y * k - laid.firstBaseline), alpha = alpha)
        return w
    }

    /** Words that wrap, with their top at [y]. Gives how tall they are. */
    fun block(words: String, x: Float, y: Float, size: Float, color: Color, room: Float, lines: Int = 4, plain: Boolean = true, alpha: Float = 1f, draw: Boolean = true): Float {
        if (words.isEmpty()) return 0f
        val laid = layout(words, size, color, plain, 0f, false, lines, room, TextAlign.Left)
        if (draw) scope.drawText(laid, topLeft = at(x, y), alpha = alpha)
        return laid.size.height / k
    }
}

/** Draws a picture of [width] by [height] pixels off the screen. */
fun picture(width: Int, height: Int, density: Float, draw: DrawScope.() -> Unit): ImageBitmap {
    val image = ImageBitmap(width, height)
    CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat()), draw)
    return image
}

/** The first [share] of a path. */
fun Path.upTo(share: Float): Path {
    if (share >= 1f) return this
    val measure = PathMeasure().also { it.setPath(this, false) }
    return Path().also { measure.getSegment(0f, measure.length * share.coerceAtLeast(0f), it, true) }
}
