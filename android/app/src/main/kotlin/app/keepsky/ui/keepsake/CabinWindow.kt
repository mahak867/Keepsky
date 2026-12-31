package app.keepsky.ui.keepsake

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.i18n.tr
import app.keepsky.core.keepsake.WindowLight
import app.keepsky.core.keepsake.WindowOpening
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.LocalReduceMotion
import java.time.Instant
import kotlin.math.min
import kotlin.math.roundToInt

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
private val pull = CubicBezierEasing(0.3f, 0f, 0.15f, 1f)

/** The blind of one flight's window. A flight that isn't going keeps it down. */
@Stable
private class Blind(private val position: State<Float>, private val isDown: () -> Boolean, val toggle: () -> Unit) {
    val at: Float get() = position.value
    val down: Boolean get() = isDown()
}

@Composable
private fun rememberBlind(f: Flight, now: Instant): Blind {
    val device = LocalDevice.current
    var down by rememberSaveable(f.id) { mutableStateOf(FlightClock.phase(f, now) == FlightPhase.Cancelled) }
    val position = animateFloatAsState(if (down) 1f else 0f, if (LocalReduceMotion.current) snap() else tween((WindowOpening.BLIND * 1000).toInt(), easing = pull))
    return remember(f.id) { Blind(position, { down }) { down = !down; device.tap(Device.Tap.Light) } }
}

@Composable
private fun Modifier.pullsBlind(blind: Blind, light: WindowLight): Modifier {
    val state = if (blind.down) tr("Closed##window blind") else tr("Open. Outside: %@", light.label)
    return clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = blind.toggle)
        .semantics { contentDescription = tr("Window shade"); stateDescription = state }
}

/** The surround of a window that fits over the details, below the buttons. Null where there is no room for one. */
private fun unitIn(size: Size, panel: Float, top: Float, density: Float): Rect? {
    val h = min(size.height - panel - top - 4 * density, size.width / UNIT_ASPECT)
    if (h < 132 * density) return null
    return Rect(Offset(size.width / 2 - h * UNIT_ASPECT / 2, top), Size(h * UNIT_ASPECT, h))
}

/** True where the page has room for a window over a panel of [panel]. */
@Composable
fun windowFits(width: Dp, height: Dp, panel: Dp): Boolean {
    val density = LocalDensity.current
    return with(density) { unitIn(Size(width.toPx(), height.toPx()), panel.toPx(), safeTop(), this.density) } != null
}

@Composable
private fun safeTop(): Float = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this) + 12.dp.toPx() }

/**
 * The window at the head of an open flight, in front of the open sky. [opening] is where the way into the flight has
 * got to: from the mark, to the window with its blind down, to the sky. Press it to pull the blind.
 */
@Composable
fun WindowBackdrop(f: Flight, now: Instant, panel: Dp, opening: () -> Float, modifier: Modifier = Modifier) {
    val light = remember(f, now) { WindowLight.of(f, now) }
    val pictures = windowPictures(light)
    val dark = Keepsky.colors.isDark
    val blind = rememberBlind(f, now)
    val top = safeTop()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val size = with(density) { Size(maxWidth.toPx(), maxHeight.toPx()) }
        val unit = remember(size, panel, top) { with(density) { unitIn(size, panel.toPx(), top, this.density) } } ?: return@BoxWithConstraints
        Canvas(Modifier.fillMaxSize()) {
            val t = opening().toDouble()
            val grown = WindowOpening.grown(t).toFloat()
            drawSkyBehind(light, pictures, alpha = WindowOpening.details(t).toFloat())
            val centre = FlightOpener.centre(this)
            val scale = lerp(FlightOpener.MARK_HEIGHT.toPx() / paneOf(unit).height, 1f, grown)
            val middle = Offset(lerp(centre.x, unit.center.x, grown), lerp(centre.y, unit.center.y, grown))
            val shown = Size(unit.width * scale, unit.height * scale)
            drawWindow(
                Rect(Offset(middle.x - shown.width / 2, middle.y - shown.height / 2), shown), light, pictures, dark,
                blind = maxOf(blind.at, 1 - WindowOpening.lifted(t).toFloat()), rim = grown,
            )
        }
        Box(
            Modifier.offset { IntOffset(unit.left.roundToInt(), unit.top.roundToInt()) }
                .size(with(density) { unit.width.toDp() }, with(density) { unit.height.toDp() }).pullsBlind(blind, light),
        )
    }
}

/** The same window as a card, where the map keeps its place beside the details. */
@Composable
fun CabinWindow(f: Flight, now: Instant, modifier: Modifier = Modifier) {
    val light = remember(f, now) { WindowLight.of(f, now) }
    val pictures = windowPictures(light)
    val dark = Keepsky.colors.isDark
    val blind = rememberBlind(f, now)
    Canvas(modifier.fillMaxWidth().height(230.dp).clip(Corner.card).pullsBlind(blind, light)) {
        drawSkyBehind(light, pictures, horizon = 0.5f)
        val h = min(size.height * 0.96f, size.width / UNIT_ASPECT)
        drawWindow(Rect(Offset(size.width / 2 - h * UNIT_ASPECT / 2, (size.height - h) / 2), Size(h * UNIT_ASPECT, h)), light, pictures, dark, blind.at)
    }
}
