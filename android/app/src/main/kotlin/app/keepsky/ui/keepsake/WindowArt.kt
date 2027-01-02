package app.keepsky.ui.keepsake

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import app.keepsky.ui.settings.AppIcon
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.keepsky.core.keepsake.WindowLight
import app.keepsky.ui.kit.TRAIL
import app.keepsky.ui.kit.WINDOW
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The plane window and the Keepsky mark have the same outline, so one can turn into the other. Drawn the way the iPhone
// does (CabinWindow.swift).

/** Where the mark sits in the drawing it comes from. */
private val markBox = Rect(207f, 97f, 817f, 927f)
private val outline by lazy { PathParser().parsePathString(WINDOW).toPath() }
private val trail by lazy { PathParser().parsePathString(TRAIL).toPath() }

const val MARK_ASPECT = 610f / 830f

/** The surround's own shape, and where its opening sits in it. */
const val UNIT_ASPECT = 750f / 920f
private val opening = Rect(0.204f, 0.168f, 0.796f, 0.832f)

fun paneOf(unit: Rect): Rect = Rect(
    unit.left + opening.left * unit.width, unit.top + opening.top * unit.height,
    unit.left + opening.right * unit.width, unit.top + opening.bottom * unit.height,
)

private fun Path.into(box: Rect): Path = Path().also {
    it.addPath(this)
    it.transform(Matrix().apply {
        translate(box.left, box.top)
        scale(box.width / markBox.width, box.height / markBox.height)
        translate(-markBox.left, -markBox.top)
    })
}

fun windowOutline(box: Rect): Path = outline.into(box)

private val face = arrayOf(0f to Color(0xFF1A4CA8), 0.6f to Color(0xFF6AA0DD), 0.85f to Color(0xFFC3D3E2), 1f to Color(0xFFF7DCBE))

/** The face of the mark, which is also the window's blind. Not clipped to its outline. */
fun DrawScope.drawBlind(box: Rect) {
    drawRect(Brush.verticalGradient(*face, startY = box.top, endY = box.bottom), box.topLeft, box.size)
    drawPath(trail.into(box), Color.White)
}

private val nightSky = arrayOf(0f to Color(0xFF101A3D), 0.54f to Color(0xFF152B5F), 1f to Color(0xFF476EB6))
private val sunriseSky = arrayOf(0f to Color(0xFF193B7D), 0.13f to Color(0xFF454381), 0.42f to Color(0xFFA3558A), 0.7f to Color(0xFFF07F5F), 1f to Color(0xFFFFE39A))

/** The app icon as the home screen shows it. The same drawings are in res/drawable, as the phone wants them. */
fun DrawScope.drawIcon(icon: AppIcon) {
    drawRect(if (icon == AppIcon.Night) Color(0xFF05060B) else Color(0xFF0C0D0F))
    val u = size.width / 1024
    val box = Rect(markBox.left * u, markBox.top * u, markBox.right * u, markBox.bottom * u)
    clipPath(windowOutline(box)) {
        drawRect(Brush.verticalGradient(*when (icon) { AppIcon.Day -> face; AppIcon.Night -> nightSky; AppIcon.Sunrise -> sunriseSky }, startY = box.top, endY = box.bottom), box.topLeft, box.size)
        if (icon == AppIcon.Night) for ((x, y) in listOf(357 to 277, 462 to 228, 644 to 244, 552 to 294, 406 to 393, 512 to 426, 301 to 443, 357 to 552)) drawCircle(Color.White.copy(alpha = 0.8f), 8 * u, Offset(x * u, y * u))
        drawPath(trail.into(box), Color.White)
    }
}

/** The mark by itself, with a soft shadow. */
fun DrawScope.drawMark(box: Rect, alpha: Float = 1f) {
    drawSoftShadow(box, Color(0xFF0E1C3C), 0.35f * alpha, spread = box.height * 0.14f, down = box.height * 0.08f)
    val shape = windowOutline(box)
    clipPath(shape) {
        drawRect(Brush.verticalGradient(*face, startY = box.top, endY = box.bottom), box.topLeft, box.size, alpha)
        drawPath(trail.into(box), Color.White, alpha)
    }
}

/** A shadow in steps, because a blur isn't there on every phone. */
private fun DrawScope.drawSoftShadow(box: Rect, color: Color, alpha: Float, spread: Float, down: Float) {
    val steps = 20
    for (i in 0 until steps) {
        val grow = spread * (1 - 2f * i / steps)
        drawPath(windowOutline(box.translate(0f, down).inflate(grow)), color, alpha = alpha / steps * 1.25f)
    }
}

// The sky

private val skies = mapOf(
    WindowLight.Sky.Night to arrayOf(0f to 0xFF070D20, 0.55f to 0xFF12264F, 1f to 0xFF33548C),
    WindowLight.Sky.Dusk to arrayOf(0f to 0xFF1A2A5E, 0.45f to 0xFF5A5590, 0.78f to 0xFFC47F74, 1f to 0xFFF0B081),
    WindowLight.Sky.Sun to arrayOf(0f to 0xFF15408F, 0.5f to 0xFF5B92D6, 0.76f to 0xFFBCD0E6, 0.9f to 0xFFF6D3AD, 1f to 0xFFF1AE7C),
    WindowLight.Sky.Day to arrayOf(0f to 0xFF1A4CA8, 0.5f to 0xFF4A86D0, 0.82f to 0xFF9CC3EC, 1f to 0xFFDCEBF8),
).mapValues { (_, stops) -> Array(stops.size) { stops[it].first to Color(stops[it].second) } }

/** The colours of the sky alone, from the top of [box] to its foot. */
fun DrawScope.drawPlainSky(light: WindowLight, box: Rect) {
    fun one(sky: WindowLight.Sky, alpha: Float) = drawRect(Brush.verticalGradient(*skies.getValue(sky), startY = box.top, endY = box.bottom), box.topLeft, box.size, alpha)
    one(light.under, 1f)
    if (light.mix > 0.02) one(light.over, light.mix.toFloat())
}

/** The light each sky throws on what lies under it. */
fun glowOf(light: WindowLight): Color {
    fun of(sky: WindowLight.Sky) = when (sky) {
        WindowLight.Sky.Night -> Color(0xFF33507F)
        WindowLight.Sky.Dusk -> Color(0xFFB0668F)
        WindowLight.Sky.Sun -> Color(0xFFEAA873)
        WindowLight.Sky.Day -> Color(0xFF7DB4EA)
    }
    return lerp(of(light.under), of(light.over), light.mix.toFloat())
}

private const val SKY_ASPECT = 1040f / 585f

private fun DrawScope.draw(image: ImageBitmap, box: Rect, alpha: Float = 1f) = drawImage(
    image, dstOffset = IntOffset(box.left.roundToInt(), box.top.roundToInt()), dstSize = IntSize(box.width.roundToInt(), box.height.roundToInt()), alpha = alpha,
)

private fun DrawScope.drawSky(light: WindowLight, pictures: WindowPictures, picture: Rect, view: Rect, alpha: Float = 1f) {
    val under = pictures[light.under]
    if (under == null) { drawPlainSky(light, view); return }
    draw(under, picture, alpha)
    if (light.mix > 0.02) pictures[light.over]?.let { draw(it, picture, alpha * light.mix.toFloat()) }
}

/** The same sky as in the window, from edge to edge behind it. The wing stays in the window. */
fun DrawScope.drawSkyBehind(light: WindowLight, pictures: WindowPictures, view: Rect = Rect(Offset.Zero, size), horizon: Float = 0.36f, alpha: Float = 1f) {
    // Only the left 70% of the picture is free of the wing.
    val h = max(view.height * 2 * max(horizon, 1 - horizon), view.width / 0.7f / SKY_ASPECT)
    val w = h * SKY_ASPECT
    val up = min(max(0f, h * 0.5f - view.height * horizon), h - view.height)
    val at = Offset(view.left - (w * 0.7f - view.width) * 0.2f, view.top - up)
    clipRect(view.left, view.top, view.right, view.bottom) { drawSky(light, pictures, Rect(at, Size(w, h)), view, alpha) }
}

// The window

/** One window in its surround, filling [unit]. [blind] is how far the blind is down: 1 is closed. */
fun DrawScope.drawWindow(unit: Rect, light: WindowLight, pictures: WindowPictures, dark: Boolean, blind: Float, rim: Float = 1f, slide: Float = 0.76f) {
    val pane = paneOf(unit)
    fun inUnit(w: Float, h: Float) = Rect(Offset(unit.center.x - unit.width * w / 2, unit.center.y - unit.height * h / 2), Size(unit.width * w, unit.height * h))
    if (rim > 0f) {
        drawSoftShadow(inUnit(0.86f, 0.89f), Color(0xFF0A1630), 0.4f * rim, spread = unit.height * 0.07f, down = unit.height * 0.04f)
        drawPath(windowOutline(inUnit(0.86f, 0.89f)), Color(0xFF3A4250), alpha = rim)
    } else drawSoftShadow(pane, Color(0xFF0E1C3C), 0.35f, spread = pane.height * 0.14f, down = pane.height * 0.08f)

    val shape = windowOutline(pane)
    clipPath(shape) {
        val h = pane.height * 1.28f
        val w = h * SKY_ASPECT
        drawSky(light, pictures, Rect(Offset(pane.center.x - w / 2 + (0.5f - slide) * (w - pane.width), pane.center.y - h / 2), Size(w, h)), pane)
        drawGlass(pane, shape)
        val up = (1 - blind) * pane.height * 1.01f
        if (blind > 0f) {
            val down = pane.translate(0f, -up)
            // Its shadow on the sky, then the handle along its foot.
            for (i in 1..5) drawRect(Color(0xFF041022), Offset(pane.left, down.bottom), Size(pane.width, pane.height * 0.012f * i), alpha = 0.09f)
            drawBlind(down)
            val foot = pane.height * 0.022f
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.9f), Color(0xFFCBD8E8)), startY = down.bottom - foot, endY = down.bottom), Offset(pane.left, down.bottom - foot), Size(pane.width, foot), alpha = min(1f, rim * 2))
        }
    }

    if (rim > 0f) clipPath(windowOutline(inUnit(0.88f, 0.91f))) {
        val surround = pictures[if (dark) WindowPicture.RimDark else WindowPicture.RimLight]
        if (surround != null) draw(surround, unit, rim)
        else drawPath(windowOutline(pane.inflate(pane.width * 0.12f)), if (dark) Color(0xFF26313F) else Color(0xFFD5D8DC), rim, Stroke(pane.width * 0.24f))
        if (light.glow > 0) pictures[WindowPicture.Sunlight]?.let { draw(it, unit, rim * light.glow.toFloat()) }
    }
}

/** Two soft panes of light, and the shadow the surround throws on the glass. */
private fun DrawScope.drawGlass(pane: Rect, shape: Path) {
    val white = { a: Float -> Color.White.copy(alpha = a) }
    drawRect(
        Brush.linearGradient(
            0.3f to white(0f), 0.305f to white(0.12f), 0.44f to white(0.04f), 0.445f to white(0f), 0.5f to white(0f), 0.505f to white(0.08f), 0.56f to white(0.02f), 0.565f to white(0f),
            start = Offset(pane.left, pane.top + pane.height * 0.25f), end = Offset(pane.right, pane.top + pane.height * 0.75f),
        ),
        pane.topLeft, pane.size,
    )
    for (i in 1..5) drawPath(shape, Color(0xFF041022), alpha = 0.11f, style = Stroke(pane.width * 0.028f * i))
}
