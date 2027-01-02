package app.keepsky.ui.sky

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightPick
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.i18n.tr
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.GuardBack
import app.keepsky.ui.kit.LocalClock
import app.keepsky.ui.pick
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.KeepskyTheme
import app.keepsky.ui.theme.LocalDisplayFont
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Space
import kotlinx.coroutines.delay

/** The room the app's own bars leave the sky, which airport it starts over, and whether distances are in miles. */
data class SkyRoom(val top: Dp, val bottom: Dp, val airport: String?, val miles: Boolean)

/** How the sky is doing. [covered] is true while a plane's card or the list of airports is open over it. */
class SkyState {
    var phase by mutableStateOf(Phase.Loading)
    var covered by mutableStateOf(false)
    /** The phone took the sky's memory back, which says nothing about the connection. */
    var cutShort = false
    /** Closes what is open. */
    var uncover: () -> Unit = {}

    enum class Phase { Loading, Shown, Failed }
}

/** Draws the sky: real land, planes at their heights, weather and town lights. It is the website's own, so all apps have the same one. */
fun interface SkySource {
    @Composable
    fun Sky(room: SkyRoom, state: SkyState, modifier: Modifier)
}

val LocalSkySource = staticCompositionLocalOf { SkySource { _, state, _ -> state.phase = SkyState.Phase.Failed } }

/** On a weak connection the page alone takes a while; its land and planes come after that. */
private const val LONGEST_LOAD_MILLIS = 45_000L

/** The colour the sky's page has before its land is there. */
private val DUSK = Color(0xFF33475F)

@Composable
fun SkyHome(flights: FlightsModel, bottomInset: Dp) {
    var attempt by remember { mutableStateOf(0) }
    var resumed by remember { mutableStateOf(false) }
    val state = remember(attempt) { SkyState() }
    val miles by flights.state.pick { it.settings.useMiles }
    val now = LocalClock.current
    // Where the next trip starts. It stays for this visit, so the sky doesn't move to another city by itself.
    val airport = remember { FlightPick.featured(flights.state.value.flights, now())?.departure?.airport?.iata?.ifBlank { null } }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LaunchedEffect(state, state.phase) {
        when (state.phase) {
            // The page says so itself once it runs. One that never does would show an empty screen for good.
            SkyState.Phase.Loading -> { delay(LONGEST_LOAD_MILLIS); state.phase = SkyState.Phase.Failed }
            SkyState.Phase.Failed -> if (state.cutShort && !resumed) { resumed = true; attempt++ }
            SkyState.Phase.Shown -> Unit
        }
    }
    GuardBack(state.covered && state.phase == SkyState.Phase.Shown) { state.uncover() }
    Box(Modifier.fillMaxSize().background(DUSK)) {
        // Dark in both appearances, as the sky is, and as the phone's own signs on top expect.
        if (state.phase == SkyState.Phase.Failed) KeepskyTheme(dark = true, LocalDisplayFont.current, LocalReduceMotion.current) {
            Column(
                Modifier.fillMaxSize().background(Keepsky.colors.sheet).verticalScroll(rememberScrollState()).padding(top = top + Space.xl, bottom = bottomInset),
                verticalArrangement = Arrangement.Center,
            ) {
                EmptyState(Icons.Rounded.CloudOff, tr("The sky couldn't be loaded"), tr("It comes from the internet. Check your connection, then try again."), action = tr("Try again"), onAction = { attempt++ })
            }
        } else {
            // With the keyboard up, the dock is behind it.
            val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            LocalSkySource.current.Sky(SkyRoom(top, if (typing) 0.dp else bottomInset, airport, miles), state, Modifier.fillMaxSize().imePadding())
            AnimatedVisibility(
                state.phase == SkyState.Phase.Loading, Modifier.align(Alignment.Center),
                enter = EnterTransition.None, exit = fadeOut(tween(if (LocalReduceMotion.current) 0 else 250)),
            ) {
                Text(tr("Loading the sky"), Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = Color.White, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
