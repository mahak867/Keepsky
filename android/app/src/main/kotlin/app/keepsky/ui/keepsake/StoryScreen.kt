package app.keepsky.ui.keepsake

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.i18n.sentences
import app.keepsky.core.i18n.tr
import app.keepsky.core.keepsake.YearStory
import app.keepsky.ui.kit.ChoiceChip
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.IconTap
import app.keepsky.ui.kit.LocalClock
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.KeepskyTheme
import app.keepsky.ui.theme.LocalDisplayFont
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Motion
import app.keepsky.ui.theme.Space
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SECONDS_PER_PAGE = 6f
private val easeOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)

/**
 * The year, page by page. Tap right or left to move, hold or use the button to pause, pull down or go Back to close.
 * It never moves on by itself with a screen reader or with animations off.
 */
@Composable
fun YearReviewScreen(year: Int, flights: FlightsModel, nav: Navigator) {
    val state by flights.state.collectAsState()
    val clock = LocalClock.current
    val miles = state.settings.useMiles
    val made by produceState<List<StoryPage>?>(null, state.flights, year, miles) {
        value = withContext(Dispatchers.Default) {
            val story = YearStory.of(year, state.flights, clock())
            story.cards(miles).map { StoryPage(it, year, story.book.isSample, story.book.flights) }
        }
    }
    val pages = made.orEmpty()
    var lightLook by rememberSaveable { mutableStateOf(false) }
    // The bars follow the picture's look, whatever the app's own is.
    KeepskyTheme(!lightLook, LocalDisplayFont.current, LocalReduceMotion.current) {
        Box(Modifier.fillMaxSize().background(Keepsky.colors.ground)) {
            if (pages.isEmpty()) {
                if (state.loaded && made != null) Column(Modifier.statusBarsPadding()) {
                    ScreenBar(tr("Year in review"), { nav.back() })
                    EmptyState(Icons.Rounded.AutoAwesome, tr("No flights this year yet."), tr("Your year fills in as your flights land."))
                }
            } else Story(pages, lightLook, { lightLook = it }) { nav.back() }
        }
    }
}

@Composable
private fun Story(pages: List<StoryPage>, lightLook: Boolean, onLook: (Boolean) -> Unit, onClose: () -> Unit) {
    val device = LocalDevice.current
    val density = LocalDensity.current
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val c = Keepsky.colors
    var index by rememberSaveable { mutableIntStateOf(0) }
    val at = index.coerceIn(pages.indices)
    val page = pages[at]
    val byItself = !reduce && !device.screenReaderOn
    var share by remember { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    var paused by rememberSaveable { mutableStateOf(false) }
    // Once someone uses the buttons at the foot, the story stops moving under them.
    var engaged by rememberSaveable { mutableStateOf(false) }
    val pull = remember { Animatable(0f) }
    val drawn = remember(at) { Animatable(if (reduce) 1f else 0f) }
    val letters = rememberLetters()
    val pictures = LocalWindowPictures.current ?: remember { WindowPictures { null } }
    val look = remember(lightLook) { PictureLook(!lightLook) }

    fun go(by: Int) {
        val next = at + by
        if (next > pages.lastIndex) return onClose()
        share = 0f
        if (next < 0) return
        index = next
        device.tap()
    }
    val move by rememberUpdatedState { by: Int -> go(by) }
    LaunchedEffect(at) { drawn.animateTo(1f, tween(1100, easing = easeOut)) }
    LaunchedEffect(pages) { for (p in pages) p.light?.let { pictures.load(it, dark = true) } }
    LaunchedEffect(at, held, paused, engaged, byItself) {
        if (!byItself || held || paused || engaged) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (share < 1f) withFrameNanos { share = minOf(1f, share + (it - last).coerceAtMost(100_000_000L) / 1e9f / SECONDS_PER_PAGE); last = it }
        // The last page waits, so it can be shared.
        if (at < pages.lastIndex) move(1)
    }

    val bars = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val under = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val unit = minOf(maxWidth / 360, (maxHeight - bars - under - TOP - FOOT) / 420).value.coerceIn(0.85f, 1.8f)
        val spoken = sentences(listOf(tr("Card %@ of %@", at + 1, pages.size), page.card.speech))
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        held = true
                        var moved = Offset.Zero
                        var up: Long? = null
                        try {
                            while (up == null) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                moved += change.positionChange()
                                if (moved.y > 0 && moved.y > abs(moved.x)) scope.launch { pull.snapTo(moved.y) }
                                if (!change.pressed) up = change.uptimeMillis
                            }
                        } finally {
                            held = false
                        }
                        val lifted = up ?: return@awaitEachGesture scope.launch { pull.animateTo(0f, Motion.snappy(reduce)) }.let { }
                        if (moved.y > 100.dp.toPx() && moved.y > abs(moved.x)) { onClose(); return@awaitEachGesture }
                        scope.launch { pull.animateTo(0f, Motion.snappy(reduce)) }
                        if (lifted - down.uptimeMillis < 300 && moved.getDistance() < 12.dp.toPx()) move(if (down.position.x < size.width / 3f) -1 else 1)
                    }
                }
                .clearAndSetSemantics {
                    contentDescription = spoken
                    liveRegion = LiveRegionMode.Polite
                    onClick(tr("Next card")) { move(1); true }
                    customActions = listOf(CustomAccessibilityAction(tr("Next card")) { move(1); true }, CustomAccessibilityAction(tr("Previous card")) { move(-1); true })
                    dismiss { onClose(); true }
                }
                .graphicsLayer {
                    translationY = pull.value
                    val small = if (reduce) 1f else 1 - pull.value.coerceIn(0f, 300.dp.toPx()) / 3000.dp.toPx()
                    scaleX = small
                    scaleY = small
                    alpha = (drawn.value * 5f).coerceIn(0f, 1f)
                },
        ) {
            val k = this.density * unit
            drawStory(
                page, look, letters, pictures, k, top = (bars + TOP).toPx() / k, bottom = (under + FOOT).toPx() / k,
                letter = (density.fontScale / unit).coerceIn(0.9f, 1.7f), progress = drawn.value,
            )
            // The status bar's icons are light on this screen.
            if (lightLook) drawRect(Brush.verticalGradient(listOf(Color(0x990B1220), Color.Transparent), endY = (bars + 8.dp).toPx()), size = Size(size.width, (bars + 8.dp).toPx()))
        }

        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = Space.edge, end = Space.xs, top = Space.xs).height(Space.touch),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Progress(pages.size, at, { if (byItself) share else 1f }, look, Modifier.weight(1f).padding(end = Space.s))
            if (byItself) IconTap(
                if (paused || engaged) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (paused || engaged) tr("Play") else tr("Pause"),
                { paused = !(paused || engaged); engaged = false },
            )
            IconTap(Icons.Rounded.Close, tr("Close"), onClose)
        }
        ShareBar(page, look, letters, pictures, lightLook, { engaged = true; onLook(it) }, { engaged = true }, compact = maxWidth < 380.dp || density.fontScale > 1.25f, Modifier.align(Alignment.BottomCenter))
    }
}

private val TOP = 60.dp
private val FOOT = 92.dp

/** One bar for each page. The page itself says "Card 2 of 9". */
@Composable
private fun Progress(count: Int, at: Int, share: () -> Float, look: PictureLook, modifier: Modifier) =
    Canvas(modifier.height(3.dp).clearAndSetSemantics { }) {
        val gap = 4.dp.toPx()
        val w = (size.width - gap * (count - 1)) / count
        val round = CornerRadius(size.height / 2)
        for (i in 0 until count) {
            val x = i * (w + gap)
            drawRoundRect(look.track.copy(alpha = 0.3f), Offset(x, 0f), Size(w, size.height), round)
            val full = if (i < at) 1f else if (i > at) 0f else share()
            if (full > 0f) drawRoundRect(look.ink, Offset(x, 0f), Size(w * full, size.height), round)
        }
    }

@Composable
private fun ShareBar(
    page: StoryPage, look: PictureLook, letters: Letters, pictures: WindowPictures, lightLook: Boolean, onLook: (Boolean) -> Unit, onUse: () -> Unit, compact: Boolean, modifier: Modifier,
) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val making = rememberPictureMaker("Keepsky-${page.year}") { storyPicture(page, look, it, pictures) }
    val share = { onUse(); making.share() }
    val save = { onUse(); making.save() }
    Box(modifier.navigationBarsPadding().padding(horizontal = Space.edge).padding(bottom = Space.m).widthIn(max = 560.dp).fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clip(Corner.big).background(c.card).padding(horizontal = 6.dp, vertical = 5.dp),
            Arrangement.spacedBy(Space.xs), Alignment.CenterVertically,
        ) {
            Row(Modifier.selectableGroup().semantics { contentDescription = tr("Card appearance") }) {
                ChoiceChip(tr("Dark"), !lightLook, { onLook(false) })
                Spacer(Modifier.padding(2.dp))
                ChoiceChip(tr("Light"), lightLook, { onLook(true) })
            }
            Spacer(Modifier.weight(1f))
            if (device.canSaveImages) IconTap(Icons.Rounded.Download, tr("Save to Photos"), save, enabled = !making.saving)
            if (compact) IconTap(Icons.Rounded.Share, tr("Share card"), share, enabled = !making.sharing)
            else PillButton(tr("Share card"), share, icon = Icons.Rounded.Share)
        }
        making.note?.let {
            Text(
                it, Modifier.align(Alignment.TopCenter).padding(bottom = 70.dp).graphicsLayer { translationY = -44.dp.toPx() }.clip(Corner.pill).background(c.raised)
                    .padding(horizontal = 14.dp, vertical = Space.s).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall, color = c.ink,
            )
        }
    }
}
