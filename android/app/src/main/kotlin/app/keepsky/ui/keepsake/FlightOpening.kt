package app.keepsky.ui.keepsake

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.keepsky.core.keepsake.WindowOpening
import app.keepsky.ui.theme.Keepsky
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Plays the way into a flight: the mark comes in over the list, then the flight's page takes over from it
 * ([rememberOpening]). Only from the list of flights; one opened from an alert or from Passport comes up at once.
 * A tap goes straight to the flight, and Back stays on the list.
 */
@Stable
class FlightOpener(private val scope: CoroutineScope) {
    /** Seconds since the mark set out, or below 0 while nothing opens. */
    var time by mutableFloatStateOf(-1f)
        private set
    var busy by mutableStateOf(false)
        private set
    /** The flight whose page should play its half when it appears. */
    var arriving: String? = null
        private set
    private var hurried = false
    /** The page is up, and the mark still over it for the moment it takes the page to say so. */
    var shown by mutableStateOf(false)
        private set
    private var play: Job? = null

    /** [show] opens the page. With [still] it does so right away. */
    fun open(id: String, still: Boolean, show: () -> Unit) {
        if (busy) return
        if (still) return show()
        hurried = false
        shown = false
        arriving = id
        time = 0f
        busy = true
        play = scope.launch {
            val start = withFrameNanos { it }
            while (time < WindowOpening.MARK && !hurried) withFrameNanos { time = (it - start) / 1e9f }
            shown = true
            show()
            // The page takes over once it is up. This is only in case it never says so.
            val asked = withFrameNanos { it }
            while (busy && withFrameNanos { it } - asked < WindowOpening.PATIENCE * 1e9) Unit
            finish()
        }
    }

    fun hurry() { hurried = true }

    /** Stays on the list. False when there was nothing to stop, or the page is already there. */
    fun cancel(): Boolean {
        if (!busy || shown) return false
        play?.cancel()
        finish()
        return true
    }

    /** The page is on screen with its own copy of the mark in the same place. True when it should go on playing. */
    internal fun landed(id: String): Boolean {
        if (arriving != id) return false
        finish()
        return !hurried
    }

    private fun finish() {
        arriving = null
        busy = false
        shown = false
        time = -1f
    }

    companion object {
        val MARK_HEIGHT = 126.dp

        /** Where the mark waits: over the list, and on the page under it, clear of the details. */
        fun centre(on: DrawScope): Offset = with(on) { Offset(size.width / 2, minOf(size.height * 0.36f, size.height * (1 - DETAILS_SHARE) - MARK_HEIGHT.toPx() / 2 - 20.dp.toPx())) }
    }
}

/** How much of the screen the resting details of a flight take. */
const val DETAILS_SHARE = 0.62f

val LocalFlightOpener = staticCompositionLocalOf<FlightOpener?> { null }

@Composable
fun rememberFlightOpener(): FlightOpener {
    val scope = rememberCoroutineScope()
    return remember { FlightOpener(scope) }
}

/** The mark coming in. Sits above the tabs and the dock. */
@Composable
fun FlightOpeningOverlay(opener: FlightOpener) {
    if (!opener.busy) return
    val ground = Keepsky.colors.sheet
    // The page is as pale as the veil by itself. Read here and not while drawing, so both change in the same frame.
    val veiled = !opener.shown
    Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }.pointerInput(opener) { detectTapGestures(onPress = { opener.hurry() }) }) {
        val t = opener.time.toDouble()
        val come = WindowOpening.mark(t).toFloat()
        if (veiled) drawRect(ground, alpha = WindowOpening.veil(t).toFloat())
        val h = FlightOpener.MARK_HEIGHT.toPx() * (0.5f + 0.5f * come)
        val at = FlightOpener.centre(this) + Offset(0f, 60.dp.toPx() * (1 - come))
        drawMark(Rect(Offset(at.x - h * MARK_ASPECT / 2, at.y - h / 2), Size(h * MARK_ASPECT, h)), alpha = come)
    }
}

/**
 * Seconds into the page's half of the opening of flight [id]; [WindowOpening.PAGE] once it is over, and from the start
 * on every page that wasn't opened from the list, that is come back to, or that was turned with the phone.
 */
@Composable
fun rememberOpening(id: String): State<Float> {
    val opener = LocalFlightOpener.current
    val time = remember(id) { mutableFloatStateOf(if (opener?.arriving == id) 0f else DONE) }
    LaunchedEffect(id) {
        if (time.floatValue >= DONE || opener == null) return@LaunchedEffect
        // One frame, so this page is on screen before the mark above it goes.
        withFrameNanos { }
        if (!opener.landed(id)) { time.floatValue = DONE; return@LaunchedEffect }
        val start = withFrameNanos { it }
        while (time.floatValue < DONE) withFrameNanos { time.floatValue = minOf(DONE, (it - start) / 1e9f) }
    }
    return time
}

private const val DONE = WindowOpening.PAGE.toFloat()
