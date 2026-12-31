package app.keepsky.ui.keepsake

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.i18n.sentences
import app.keepsky.core.i18n.tr
import app.keepsky.core.keepsake.PassFacts
import app.keepsky.core.model.Flight
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.Glyph
import app.keepsky.ui.kit.Heading
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Space
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.Instant

/** On an open flight: the pass in its pocket. Press it for the whole one. */
@Composable
fun PassCard(f: Flight, now: Instant, onOpen: () -> Unit) {
    val c = Keepsky.colors
    val facts = remember(f, now) { PassFacts.of(f, now) }
    val letters = rememberLetters()
    KeepskyCard(onClick = onOpen, padding = PaddingValues(start = 20.dp, end = Space.l)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.l), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(82.dp, 88.dp).clipToBounds(), Alignment.TopCenter) {
                Canvas(Modifier.offset(y = 14.dp).requiredSize(76.dp, 76.dp / PASS_ASPECT).graphicsLayer { rotationZ = -5f }) { drawPass(facts, letters) }
            }
            Column(Modifier.weight(1f).padding(vertical = 14.dp)) {
                Heading(tr("Keepsake pass"), MaterialTheme.typography.titleMedium)
                Text(
                    if (facts.stamp == null) tr("It follows this flight, and gets a stamp when you land.") else tr("Stamped on arrival. Yours to keep or share."),
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
            }
            Icon(Glyph.Forward, null, Modifier.size(20.dp), tint = c.muted)
        }
    }
}

@Composable
fun PassScreen(id: String, flights: FlightsModel, nav: Navigator) {
    val state by flights.state.collectAsState()
    val now by rememberNow(20_000)
    var last by remember(id) { mutableStateOf<Flight?>(null) }
    val f = state.flights.firstOrNull { it.id == id } ?: last
    LaunchedEffect(f) { last = f }
    Column(Modifier.fillMaxSize().background(Keepsky.colors.sheet).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(tr("Keepsake pass"), { nav.back() }, Modifier.widthIn(max = Space.reading))
        if (f == null) {
            if (state.loaded) EmptyState(
                Icons.Rounded.TravelExplore, tr("This flight isn't in your list"), tr("It may have been deleted. Your other flights are where you left them."),
                action = tr("My flights"), onAction = { nav.back() },
            )
            return@Column
        }
        val facts = remember(f, now) { PassFacts.of(f, now) }
        val seat = f.seat?.ifBlank { null }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = minOf(maxWidth - 72.dp, 330.dp, maxOf(180.dp, (maxHeight - 210.dp) * PASS_ASPECT))
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = Space.xl),
                Arrangement.spacedBy(36.dp), Alignment.CenterHorizontally,
            ) {
                PassInHand(facts, seat, width, Modifier.padding(top = 18.dp))
                Column(Modifier.widthIn(max = 420.dp), Arrangement.spacedBy(Space.m)) {
                    PictureButtons(tr("Share picture"), "Keepsky-${facts.number.filter(Char::isLetterOrDigit)}") { passPicture(facts, it) }
                    Text(
                        if (seat == null) tr("A souvenir, not a boarding pass: an airport can't scan it. It never shows a booking code.")
                        else tr("A souvenir, not a boarding pass: an airport can't scan it. The picture you share leaves out your seat."),
                        Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = Keepsky.colors.muted, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * The pass with thickness, a shadow and foil that catches the light. It leans towards a finger, and with the hand that
 * holds the phone unless animations are off.
 */
@Composable
private fun PassInHand(facts: PassFacts, seat: String?, width: Dp, modifier: Modifier = Modifier) {
    val letters = rememberLetters()
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val rest = Offset(-0.42f, 0.34f)
    val lean = remember { Animatable(rest, Offset.VectorConverter) }
    val up = remember { Animatable(0f) }
    var held by remember { mutableStateOf(false) }
    val tilt = LocalHandTilt.current
    LaunchedEffect(Unit) { up.animateTo(1f, if (reduce) tween(200) else spring(0.82f, 103f)) }
    if (tilt != null && !reduce) LaunchedEffect(tilt) {
        // A phone on a table still trembles a little on the sensor, and that isn't worth drawing the pass again for.
        tilt.lean().distinctUntilChanged { a, b -> (a - b).getDistance() < 0.015f }.collectLatest { t -> if (!held) lean.animateTo(Offset((rest.x + t.x).coerceIn(-1f, 1f), (rest.y + t.y).coerceIn(-1f, 1f)), spring(stiffness = Spring.StiffnessMedium)) }
    }
    val spoken = sentences(listOfNotNull(facts.spoken, seat?.let { tr("Seat %@", it) }))
    Canvas(
        modifier.size(width, width / PASS_ASPECT)
            .pointerInput(Unit) {
                fun toward(at: Offset) = Offset((at.x / size.width * 2 - 1).coerceIn(-1f, 1f), (1 - at.y / size.height * 2).coerceIn(-1f, 1f))
                awaitEachGesture {
                    // Doesn't take the finger away from the page, which may have to scroll.
                    val down = awaitFirstDown(requireUnconsumed = false)
                    held = true
                    scope.launch { lean.animateTo(toward(down.position), spring(stiffness = 900f)) }
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.positionChanged()) scope.launch { lean.animateTo(toward(change.position), spring(stiffness = 900f)) }
                        }
                    } finally {
                        held = false
                        scope.launch { lean.animateTo(rest, spring(0.7f, 110f)) }
                    }
                }
            }
            .semantics { contentDescription = spoken; role = Role.Image }
            .graphicsLayer {
                val l = lean.value
                val u = up.value
                cameraDistance = 11f
                rotationX = l.y * 12f - if (reduce) 0f else (1 - u) * 34f
                rotationY = l.x * 18f
                rotationZ = l.x * 1.4f
                alpha = u.coerceIn(0f, 1f)
                if (!reduce) { scaleX = 0.9f + 0.1f * u; scaleY = scaleX; translationY = (1 - u) * 60.dp.toPx() }
            },
    ) {
        val l = lean.value
        val d = this.density
        // The shadow, then the card's thickness, seen along the edge that is turned away.
        val under = Rect(Offset(-l.x * 10 * d, (16 + l.y * 8) * d), size)
        for (i in -10..14) under.inflate(i * 1.8f * d).let { drawRoundRect(Color(0xFF0A1226), it.topLeft, it.size, CornerRadius((18 + i * 1.6f).coerceAtLeast(4f) * d), alpha = 0.022f) }
        for (i in 1..3) translate(l.x * (4 - i) * 1.1f * d, -l.y * (4 - i) * 0.9f * d) { drawPath(passOutline(size.width), listOf(Color(0xFFA8936D), Color(0xFFBDA985), Color(0xFFCDBD9F))[i - 1]) }
        drawPass(facts, letters, seat, lean = l.x * 0.55f + l.y * 0.25f)
    }
}

/**
 * Share, and keep on the phone where that needs no permission. The picture is made only when asked for, off the
 * screen's thread, by [draw].
 */
@Composable
fun PictureButtons(shareLabel: String, name: String, modifier: Modifier = Modifier, draw: (Letters) -> ImageBitmap) {
    val making = rememberPictureMaker(name, draw)
    val device = LocalDevice.current
    Column(modifier, Arrangement.spacedBy(Space.s)) {
        PrimaryButton(shareLabel, making::share, Modifier.fillMaxWidth(), Icons.Rounded.Share, busy = making.sharing)
        if (device.canSaveImages) SoftButton(tr("Save to Photos"), making::save, Modifier.fillMaxWidth(), Icons.Rounded.Download, busy = making.saving)
        making.note?.let { Text(it, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall, color = Keepsky.colors.muted, textAlign = TextAlign.Center) }
    }
}
