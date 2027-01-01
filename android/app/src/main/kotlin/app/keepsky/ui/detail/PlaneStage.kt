package app.keepsky.ui.detail

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.keepsky.core.i18n.tr
import app.keepsky.core.plane.PlaneShape
import app.keepsky.core.plane.PlaneStudio
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.LocalReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.min
import kotlin.math.roundToInt

private val settle = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
private const val ASPECT = 1.6f
/** As wide as a picture gets while the plane turns: sharp enough on the move, and quick to draw. */
private const val MOVING = 480
/** A fine picture is worked out at twice its size; phones that give an app little memory get a smaller one. */
private val STILL = if (Runtime.getRuntime().maxMemory() >= 250L shl 20) 960 else 560

/** The plane itself, to turn with a finger: soft lamps, and a floor that mirrors it a little. [type] has a model of its own. */
@Composable
fun PlaneStage(type: String, name: String, airline: String, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    val dark = c.isDark
    val reduce = LocalReduceMotion.current
    val device = LocalDevice.current
    val scope = rememberCoroutineScope()
    val turn = remember { Animatable(if (reduce) 38f else -72f) }
    var tip by rememberSaveable { mutableFloatStateOf(13f) }
    var touched by rememberSaveable { mutableStateOf(false) }
    val drawing = remember { Mutex() }

    var failed by remember(type, airline, dark) { mutableStateOf(false) }
    val studio by produceState<PlaneStudio?>(null, type, airline, dark) {
        value = withContext(Dispatchers.Default) {
            // Without the paint there would be a plane with no windows; then the facts above have to do.
            try {
                PlaneShape.read(type)?.let { s ->
                    val paints = s.pictures.map { device.paint(it) }
                    if (paints.any { it == null }) null else PlaneStudio(s, paints, PlaneStudio.tail(airline), dark)
                }
            } catch (_: OutOfMemoryError) {
                null
            }
        }
        if (value == null) failed = true
    }
    if (failed) return

    BoxWithConstraints(
        modifier.fillMaxWidth().heightIn(max = 380.dp).aspectRatio(ASPECT, matchHeightConstraintsFirst = false).clip(Corner.inner).background(if (dark) Color(0xFF111318) else Color(0xFFE7ECF3))
            .pointerInput(reduce) {
                var fast = VelocityTracker()
                // Only sideways: a drag up or down belongs to the page.
                detectHorizontalDragGestures(
                    onDragStart = { fast = VelocityTracker(); touched = true; scope.launch { turn.stop() } },
                    onDragEnd = {
                        val further = fast.calculateVelocity().x / density * 0.0875f
                        if (!reduce) scope.launch { turn.animateTo(turn.value + further, tween(900, easing = settle)) }
                    },
                ) { change, by ->
                    fast.addPosition(change.uptimeMillis, change.position)
                    tip = (tip + (change.position.y - change.previousPosition.y) / density * 0.2f).coerceIn(3f, 60f)
                    scope.launch { turn.snapTo(turn.value + by / density * 0.55f) }
                    change.consume()
                }
            }
            .clearAndSetSemantics {
                contentDescription = tr("%@ in 3D", name)
                fun by(degrees: Float) = { scope.launch { if (reduce) turn.snapTo(turn.value + degrees) else turn.animateTo(turn.value + degrees, tween(400)) }; true }
                customActions = listOf(CustomAccessibilityAction(tr("Turn left"), by(-30f)), CustomAccessibilityAction(tr("Turn right"), by(30f)))
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val wide = constraints.maxWidth; val high = constraints.maxHeight
        var picture by remember { mutableStateOf<ImageBitmap?>(null) }
        val seen by animateFloatAsState(if (picture == null) 0f else 1f, tween(if (reduce) 0 else 400), label = "plane")

        LaunchedEffect(studio, wide, high) {
            val s = studio ?: return@LaunchedEffect
            if (wide <= 0 || high <= 0) return@LaunchedEffect
            suspend fun draw(width: Int, smooth: Boolean): ImageBitmap? = withContext(Dispatchers.Default) {
                val job = currentCoroutineContext()
                // The studio draws one picture at a time; one that isn't wanted any more stops by itself.
                drawing.withLock {
                    try {
                        val h = (width * high.toFloat() / wide).roundToInt().coerceAtLeast(1)
                        val k = if (smooth) 2 else 1
                        val at = IntArray(width * h * k * k)
                        val whole = s.draw(width * k, h * k, turn.value, tip, at) { job.isActive }
                        if (smooth) s.rest()
                        if (!whole) return@withLock null
                        val out = if (smooth) IntArray(width * h).also { PlaneStudio.halve(at, width * 2, h * 2, it) } else at
                        device.picture(out, width, h)
                    } catch (_: OutOfMemoryError) {
                        s.rest()
                        if (picture == null) failed = true
                        null
                    }
                }
            }
            suspend fun moved(from: Pair<Float, Float>) { snapshotFlow { turn.value to tip }.first { it != from } }

            if (!reduce) launch { turn.animateTo(38f, tween(1700, easing = settle)) }
            var drawn: Pair<Float, Float>? = null
            while (true) {
                val now = turn.value to tip
                if (now != drawn) {
                    // While it turns, one quick picture after another.
                    draw(min(wide, MOVING), false)?.let { picture = it }
                    drawn = now
                    withFrameNanos { }
                } else if (withTimeoutOrNull(140) { moved(now) } == null) {
                    // Once it rests, a fine one, unless it is turned again before that is ready.
                    coroutineScope {
                        val fine = async { draw(min(wide, STILL), true) }
                        val watch = launch { moved(now); fine.cancel() }
                        fine.join()
                        if (!fine.isCancelled) { fine.await()?.let { picture = it }; watch.join() } else watch.cancel()
                    }
                }
            }
        }
        picture?.let { p -> Canvas(Modifier.fillMaxSize()) { drawImage(p, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = seen, filterQuality = FilterQuality.Medium) } }
        if (picture != null && !touched) Text(tr("Drag to turn"), Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = c.muted)
    }
}
