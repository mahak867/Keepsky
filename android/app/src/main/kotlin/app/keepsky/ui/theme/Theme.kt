package app.keepsky.ui.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.keepsky.core.i18n.Language
import app.keepsky.core.i18n.Languages

/**
 * Keepsky's colours, the same ones the iPhone app and the website use (docs/DESIGN.md, "Black gloss"): black, white
 * and grey, with the blue of the mark for what can be pressed. Colour otherwise comes from what a screen shows.
 */
@Immutable
data class KeepskyColors(
    val isDark: Boolean,
    /** The route, your own flight, the one main action. */
    val route: Color,
    /** The blue under white text. */
    val routeFill: Color,
    /** Live data, altitude, links between things. */
    val sky: Color,
    /** A route on the globe: magenta, which no map colour comes near. */
    val mapLine: Color,
    val ok: Color,
    val warn: Color,
    val bad: Color,
    val ground: Color,
    val sheet: Color,
    val card: Color,
    /** A card on a card, a pressed row, a text field. */
    val raised: Color,
    val line: Color,
    val ink: Color,
    val muted: Color,
    val gateTile: Color,
    val gateInk: Color,
) {
    companion object {
        val Dark = KeepskyColors(
            isDark = true,
            route = Color(0xFF8BB7F0), routeFill = Color(0xFF2E63C6), sky = Color(0xFF8BB7F0), mapLine = Color(0xFFFF4FB8),
            ok = Color(0xFF66CF99), warn = Color(0xFFF1B27A), bad = Color(0xFFFF6B6B),
            ground = Color(0xFF050506), sheet = Color(0xFF070708), card = Color(0xFF141417), raised = Color(0xFF232328),
            line = Color(0xFF35353B), ink = Color(0xFFF7F7F9), muted = Color(0xFFA9AEB8),
            gateTile = Color(0xFF262A31), gateInk = Color.White,
        )
        val Light = KeepskyColors(
            isDark = false,
            route = Color(0xFF1A4CA8), routeFill = Color(0xFF1A4CA8), sky = Color(0xFF1A4CA8), mapLine = Color(0xFFC2187A),
            ok = Color(0xFF17683F), warn = Color(0xFF94480A), bad = Color(0xFFB82A2A),
            ground = Color(0xFFEEF1F5), sheet = Color(0xFFF4F6F8), card = Color.White, raised = Color(0xFFE3E8EF),
            line = Color(0xFFD3D9E1), ink = Color(0xFF0B1220), muted = Color(0xFF566070),
            gateTile = Color(0xFF0C0D0F), gateInk = Color.White,
        )
    }
}

val LocalColors = staticCompositionLocalOf { KeepskyColors.Dark }

/** True when the phone's animations are off: nothing loops, and moves become short fades. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** Rounded, heavy letters for airport codes, times and counts. */
val LocalDisplayFont = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

object Keepsky {
    val colors: KeepskyColors @Composable get() = LocalColors.current
    val type: DisplayType @Composable get() = DisplayType(LocalDisplayFont.current)
}

/** Text sizes for figures and codes. Everything else uses MaterialTheme.typography. */
@Immutable
class DisplayType(private val family: FontFamily) {
    val hero: TextStyle get() = style(44, 48, FontWeight.ExtraBold)
    val code: TextStyle get() = style(34, 38, FontWeight.ExtraBold)
    val time: TextStyle get() = style(26, 30, FontWeight.ExtraBold)
    val title: TextStyle get() = style(30, 36, FontWeight.ExtraBold)
    val figure: TextStyle get() = style(20, 24, FontWeight.ExtraBold)
    val small: TextStyle get() = style(15, 20, FontWeight.Bold)
    val tiny: TextStyle get() = style(12, 16, FontWeight.Bold)

    private fun style(size: Int, line: Int, weight: FontWeight) =
        TextStyle(fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)
}

/** One 4 and 8 point grid for every screen. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    /** From the screen's edge to the content. */
    val edge = 16.dp
    /** The smallest thing a finger should have to hit. */
    val touch = 48.dp
    /** Text and cards stop growing here on tablets and unfolded phones. */
    val reading = 640.dp
}

object Corner {
    val card = RoundedCornerShape(22.dp)
    /** The one rich card on a screen: the next flight, the totals. */
    val big = RoundedCornerShape(26.dp)
    val inner = RoundedCornerShape(14.dp)
    val tile = RoundedCornerShape(10.dp)
    val pill = RoundedCornerShape(50)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
}

object Motion {
    /** Taps, toggles, small state changes. */
    fun <T> snappy(reduce: Boolean): FiniteAnimationSpec<T> = if (reduce) tween(150) else spring(dampingRatio = 0.86f, stiffness = 385f)
    /** Cards appearing, progress, the camera. */
    fun <T> smooth(reduce: Boolean): FiniteAnimationSpec<T> = if (reduce) tween(150) else spring(dampingRatio = 0.9f, stiffness = 158f)
    /** A flight added, a landing, a like. */
    fun <T> bouncy(reduce: Boolean): AnimationSpec<T> = if (reduce) tween(150) else spring(dampingRatio = 0.6f, stiffness = 420f)
}

/** A tint behind words of the same colour. Fainter in light, where the words would sink into it. */
fun KeepskyColors.wash(tint: Color): Color = tint.copy(alpha = if (isDark) 0.15f else 0.10f)

private val pane = Brush.verticalGradient(listOf(Color(0xFF1C1C20), Color(0xFF0A0A0C)))
private val paneEdge = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.30f), 0.12f to Color.White.copy(alpha = 0.10f), 1f to Color.White.copy(alpha = 0.07f))

/**
 * One pane of polished black glass: lit along its top edge, darker at the foot. For cards and the dock only, and never
 * one on another; what sits on it is a tint. In light it is a plain white card.
 */
@Composable
fun Modifier.gloss(shape: Shape = Corner.card): Modifier =
    if (Keepsky.colors.isDark) clip(shape).background(pane).border(1.dp, paneEdge, shape) else clip(shape).background(Keepsky.colors.card)

/**
 * The ground of the one rich card on a screen. In black its [colours] stay only as light in the top corner; in light
 * the card keeps them whole. Two faint trails cross it.
 */
@Composable
fun Modifier.hero(colours: List<Color>, shape: Shape = Corner.big): Modifier {
    val dark = LocalLook.current
    return clip(shape).drawBehind {
        if (dark) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF1D1F26), Color(0xFF0A0A0C))))
            drawRect(Brush.radialGradient(listOf(colours.last().copy(alpha = 0.5f), Color.Transparent), Offset(size.width, 0f), 300.dp.toPx()))
        } else drawRect(Brush.linearGradient(colours, Offset.Zero, Offset(size.width, size.height)))
        for (off in listOf(0f, 7.dp.toPx())) {
            val trail = Path().apply {
                moveTo(-10f, size.height * 0.92f + off)
                quadraticBezierTo(size.width * 0.55f, size.height * 0.55f + off, size.width + 10f, size.height * 0.18f + off)
            }
            drawPath(trail, Color.White.copy(alpha = 0.10f), style = Stroke(1.2.dp.toPx()))
        }
    }.border(1.dp, Color.White.copy(alpha = 0.14f), shape)
}

/** Whether the app is in black, also inside a card that keeps the dark palette in light. */
val LocalLook = staticCompositionLocalOf { true }

@Composable
fun KeepskyTheme(dark: Boolean, displayFont: FontFamily, reduceMotion: Boolean = false, content: @Composable () -> Unit) {
    val c = if (dark) KeepskyColors.Dark else KeepskyColors.Light
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.route, onPrimary = Color.White, primaryContainer = c.routeFill, onPrimaryContainer = Color.White,
            secondary = c.sky, onSecondary = c.ground, secondaryContainer = c.raised, onSecondaryContainer = c.ink,
            tertiary = c.ok, background = c.ground, onBackground = c.ink, surface = c.sheet, onSurface = c.ink,
            surfaceVariant = c.raised, onSurfaceVariant = c.muted, surfaceTint = c.sheet, outline = c.line, outlineVariant = c.line,
            error = c.bad, onError = c.ground,
        )
    } else {
        lightColorScheme(
            primary = c.route, onPrimary = Color.White, primaryContainer = c.routeFill, onPrimaryContainer = Color.White,
            secondary = c.sky, onSecondary = Color.White, secondaryContainer = c.raised, onSecondaryContainer = c.ink,
            tertiary = c.ok, background = c.ground, onBackground = c.ink, surface = c.sheet, onSurface = c.ink,
            surfaceVariant = c.raised, onSurfaceVariant = c.muted, surfaceTint = c.sheet, outline = c.line, outlineVariant = c.line,
            error = c.bad, onError = Color.White,
        )
    }
    // These have words longer than a narrow line with large text, and have to divide them. The phone knows where.
    val divide = if (Languages.now.language in setOf(Language.German, Language.French, Language.Spanish)) Hyphens.Auto else Hyphens.None
    val base = Typography().let {
        it.copy(
            titleLarge = it.titleLarge.copy(hyphens = divide), titleMedium = it.titleMedium.copy(hyphens = divide),
            bodyLarge = it.bodyLarge.copy(hyphens = divide), bodyMedium = it.bodyMedium.copy(hyphens = divide), bodySmall = it.bodySmall.copy(hyphens = divide),
            labelLarge = it.labelLarge.copy(hyphens = divide),
        )
    }
    CompositionLocalProvider(LocalColors provides c, LocalLook provides dark, LocalReduceMotion provides reduceMotion, LocalDisplayFont provides displayFont) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = Shapes(small = Corner.tile, medium = Corner.inner, large = Corner.card),
            typography = base.copy(
                titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            ),
            content = content,
        )
    }
}
