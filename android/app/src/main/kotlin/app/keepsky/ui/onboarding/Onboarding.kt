package app.keepsky.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.geo.GlobeCamera
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Coord
import app.keepsky.ui.globe.Globe
import app.keepsky.ui.globe.GlobeMark
import app.keepsky.ui.globe.GlobePlane
import app.keepsky.ui.globe.GlobeRoute
import app.keepsky.ui.globe.GlobeScene
import app.keepsky.ui.globe.rememberGlobeState
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.KeepskyColors
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Motion
import app.keepsky.ui.theme.Space

private enum class Page { Welcome, Alerts, Start }

private val london = Coord(51.47, -0.45)
private val delhi = Coord(28.56, 77.10)

/**
 * Three short pages: what Keepsky does, why it asks to notify you, and a first flight. [onAddFlight] ends it on the
 * add screen; [onDone] ends it on the list.
 */
@Composable
fun OnboardingScreen(flights: FlightsModel, onDone: () -> Unit, onAddFlight: () -> Unit = onDone) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val reduce = LocalReduceMotion.current
    var page by rememberSaveable { mutableStateOf(Page.Welcome) }
    val finish = { samples: Boolean -> flights.updateSettings { it.copy(onboarded = true, sampleTrips = samples || it.sampleTrips) } }
    val next = { page = if (page == Page.Welcome && !device.alertsAllowed.value) Page.Alerts else Page.Start }

    BoxWithConstraints(Modifier.fillMaxSize().background(c.sheet)) {
        // Large letters need more of the screen than the globe does.
        val top = maxHeight * if (LocalDensity.current.fontScale >= 1.4f) 0.26f else 0.5f
        Backdrop(page, PaddingValues(bottom = maxHeight - top))
        PillButton(tr("Skip"), { if (page != Page.Start) page = Page.Start else { finish(false); onDone() } }, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(Space.s), tint = Color.White)
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(maxHeight - top).clip(Corner.sheet).background(c.sheet), horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(
                page, Modifier.weight(1f).widthIn(max = Space.reading).fillMaxWidth(),
                transitionSpec = { (fadeIn(Motion.smooth(reduce)) + if (reduce) fadeIn() else slideInHorizontally(Motion.smooth(reduce)) { it / 6 }) togetherWith fadeOut(Motion.snappy(reduce)) },
            ) { shown ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = Space.xl, end = Space.xl, top = 28.dp, bottom = Space.s), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    val (title, text) = when (shown) {
                        Page.Welcome -> tr("Follow every flight") to tr("Add a flight and Keepsky follows it for you: the gate, delays, where the plane is and when it lands.")
                        Page.Alerts -> tr("Don't miss a gate change") to tr("Gates and times change while you're on the way to the airport. Keepsky keeps checking and tells you, even when the app is closed.")
                        Page.Start -> tr("Which flight is next?") to tr("Add it by its number, or look around with a few made-up trips first.")
                    }
                    Text(title, Modifier.semantics { heading() }, style = Keepsky.type.title, color = c.ink)
                    Text(text, style = MaterialTheme.typography.bodyLarge, color = c.muted)
                    when (shown) {
                        Page.Welcome -> Text(tr("Nothing to sign up for. Your list of flights is kept on this phone."), style = MaterialTheme.typography.bodyLarge, color = c.muted)
                        Page.Alerts -> ExampleAlert()
                        Page.Start -> Unit
                    }
                }
            }
            Column(Modifier.widthIn(max = Space.reading).fillMaxWidth().padding(horizontal = Space.xl).navigationBarsPadding().padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                when (page) {
                    Page.Welcome -> PrimaryButton(tr("Continue"), next, Modifier.fillMaxWidth())
                    Page.Alerts -> {
                        PrimaryButton(tr("Turn on alerts"), { device.requestAlerts { page = Page.Start } }, Modifier.fillMaxWidth())
                        SoftButton(tr("Not now"), next, Modifier.fillMaxWidth())
                    }
                    Page.Start -> {
                        PrimaryButton(tr("Add a flight"), { finish(false); onAddFlight() }, Modifier.fillMaxWidth(), Icons.Rounded.Add)
                        SoftButton(tr("Try a sample trip"), { finish(true); onDone() }, Modifier.fillMaxWidth())
                    }
                }
                Dots(page)
            }
        }
    }
}

/** One globe under all three pages. It moves in as the story does. */
@Composable
private fun Backdrop(page: Page, covered: PaddingValues) {
    val reduce = LocalReduceMotion.current
    val now by rememberNow(60_000)
    val view = when (page) {
        Page.Welcome -> GlobeCamera(Coord(24.0, 34.0), 0.92)
        Page.Alerts -> GlobeCamera.fitting(listOf(london, delhi), margin = 0.72)
        Page.Start -> GlobeCamera(Coord(12.0, 60.0), 0.92)
    }
    val globe = rememberGlobeState(view)
    LaunchedEffect(page) { globe.goTo(view, animate = !reduce) }
    val spot = GeoMath.interpolate(london, delhi, 0.55)
    val scene = GlobeScene(
        listOf(GlobeRoute(london, delhi, 0.55)), listOf(GlobeMark(london, "LHR", true), GlobeMark(delhi, "DEL", true)),
        listOf(GlobePlane(spot, GeoMath.bearing(spot, delhi), live = false, label = tr("Example"))),
    )
    Box(Modifier.fillMaxSize().clearAndSetSemantics { }) { Globe(globe, scene, "", now, Modifier.fillMaxSize(), covered, interactive = false) }
}

/** What an alert looks like, so the question that follows makes sense. */
@Composable
private fun ExampleAlert() {
    val c = Keepsky.colors
    val words = tr("Gate %@ → %@", "B12", "C3")
    Row(
        Modifier.fillMaxWidth().clip(Corner.inner).background(c.card).border(1.dp, c.line, Corner.inner).padding(14.dp).clearAndSetSemantics { contentDescription = "${tr("Example")}: $words" },
        horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(Corner.tile).background(KeepskyColors.Dark.routeFill), Alignment.Center) { Icon(Icons.Rounded.NotificationsActive, null, Modifier.size(20.dp), tint = Color.White) }
        Column(Modifier.weight(1f)) {
            Text(words, style = Keepsky.type.small, color = c.ink)
            Text(tr("Boarding in %@", tr("%@ min", 35)), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        Text(tr("Example"), style = MaterialTheme.typography.labelSmall, color = c.muted)
    }
}

@Composable
private fun Dots(page: Page) {
    val c = Keepsky.colors
    val reduce = LocalReduceMotion.current
    Row(
        Modifier.fillMaxWidth().padding(top = Space.xs).clearAndSetSemantics { contentDescription = tr("Page %@ of %@", page.ordinal + 1, Page.entries.size) },
        Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        for (p in Page.entries) {
            val width by animateDpAsState(if (p == page) 20.dp else 6.dp, Motion.snappy(reduce))
            Box(Modifier.width(width).height(6.dp).clip(Corner.pill).background(if (p == page) c.ink else c.muted.copy(alpha = 0.4f)))
        }
    }
}
