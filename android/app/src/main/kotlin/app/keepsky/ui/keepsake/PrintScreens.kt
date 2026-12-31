package app.keepsky.ui.keepsake

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.i18n.tr
import app.keepsky.core.keepsake.Print
import app.keepsky.core.keepsake.PrintTrait
import app.keepsky.core.model.Flight
import app.keepsky.ui.flights.SampleNotice
import app.keepsky.ui.kit.ChoiceChip
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Motion
import app.keepsky.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant

private val PrintTrait.icon: ImageVector
    get() = when (this) {
        PrintTrait.Polar -> Icons.Rounded.AcUnit
        PrintTrait.DateLine -> Icons.Rounded.EditCalendar
        PrintTrait.Equator, PrintTrait.UltraLongHaul -> Icons.Rounded.Public
        PrintTrait.Sunrise, PrintTrait.Sunset -> Icons.Rounded.WbTwilight
        PrintTrait.RedEye -> Icons.Rounded.Bedtime
        PrintTrait.ChasingSun -> Icons.Rounded.LightMode
        PrintTrait.Diverted -> Icons.Rounded.AltRoute
        PrintTrait.NewCountry -> Icons.Rounded.Flag
        PrintTrait.Holding -> Icons.Rounded.Cached
        PrintTrait.Early -> Icons.Rounded.Speed
        PrintTrait.LongHaul -> Icons.Rounded.Flight
        PrintTrait.NewAirport -> Icons.Rounded.Place
    }

/** Your own flights and the sample trips are numbered apart. */
private fun printOf(f: Flight, flights: List<Flight>): Print = Print.of(f, flights.filter { it.isSample == f.isSample })

@Composable
private fun PrintFace(print: Print, format: PrintFormat, miles: Boolean, modifier: Modifier = Modifier, progress: () -> Float = { 1f }, seal: () -> Float = { 1f }) {
    val letters = rememberLetters()
    Canvas(modifier.fillMaxWidth().aspectRatio(format.aspect).clip(Corner.inner).semantics { contentDescription = print.spoken; role = Role.Image }) {
        drawPrint(print, format, letters, miles, progress(), seal())
    }
}

/** The print on a flight that is over. For a day after landing its trail draws itself in, once. */
@Composable
fun PrintCard(f: Flight, flights: List<Flight>, now: Instant, miles: Boolean, seen: Set<String>, onSeen: (String) -> Unit) {
    val print = remember(f, flights) { printOf(f, flights) }
    val reduce = LocalReduceMotion.current
    val isNew = remember(f.id) { f.id !in seen && Duration.between(f.arrival.best, now) < Duration.ofHours(24) }
    val trail = remember(f.id) { Animatable(if (isNew && !reduce) 0f else 1f) }
    val seal = remember(f.id) { Animatable(if (isNew && !reduce) 0f else 1f) }
    val device = LocalDevice.current
    LaunchedEffect(f.id) {
        if (!isNew) return@LaunchedEffect
        onSeen(f.id)
        if (trail.value == 1f) return@LaunchedEffect
        trail.animateTo(1f, tween(1200, easing = FastOutSlowInEasing))
        seal.animateTo(1f, Motion.bouncy(false))
        device.tap()
    }
    KeepskyCard {
        SectionTitle(tr("Keepsky print"), icon = Icons.Rounded.Gesture)
        if (isNew) Text(tr("Your print is ready"), style = MaterialTheme.typography.titleMedium, color = Keepsky.colors.ink)
        PrintFace(print, PrintFormat.Card, miles, progress = { trail.value }, seal = { seal.value })
        Traits(print)
        PrintButtons(print, miles)
    }
}

@Composable
private fun Traits(print: Print) {
    val c = Keepsky.colors
    for (t in print.traits) Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.m)) {
        Icon(t.icon, null, Modifier.padding(top = 1.dp).size(20.dp), tint = c.route)
        Column {
            Text(t.title, style = MaterialTheme.typography.titleSmall, color = c.ink)
            Text(t.explanation, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}

@Composable
private fun PrintButtons(print: Print, miles: Boolean) {
    val name = "Keepsky-${print.fromCode}-${print.toCode}-${Print.sealLabel(print.sealNumber)}"
    val wallpaper = rememberPictureMaker("$name-wallpaper") { printPicture(print, PrintFormat.Wallpaper, it, miles) }
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        PictureButtons(tr("Share"), name) { printPicture(print, PrintFormat.Card, it, miles) }
        SoftButton(tr("Wallpaper"), wallpaper::share, Modifier.fillMaxWidth(), Icons.Rounded.Wallpaper, busy = wallpaper.sharing)
    }
}

/** Every print, newest first, by what it earned. */
@Composable
fun PrintsScreen(flights: FlightsModel, nav: Navigator) {
    val state by flights.state.collectAsState()
    val now by rememberNow(60_000)
    // A long logbook takes a moment, since every print is numbered against all of it.
    val made by produceState<List<Print>?>(null, state.flights, now) { value = withContext(Dispatchers.Default) { Print.all(state.flights, now) } }
    val prints = made.orEmpty()
    val traits = remember(prints) { Print.traits(prints) }
    var picked by rememberSaveable { mutableStateOf<PrintTrait?>(null) }
    val shown = picked?.takeIf { it in traits }?.let { t -> prints.filter { t in it.traits } } ?: prints
    Column(Modifier.fillMaxSize().background(Keepsky.colors.sheet).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(tr("Keepsky Prints"), { nav.back() }, Modifier.widthIn(max = Space.reading))
        if (state.loaded && made?.isEmpty() == true) {
            EmptyState(Icons.Rounded.Gesture, tr("No prints yet"), tr("After each of your flights lands, Keepsky draws its print from the real path and the sky outside."))
            return@Column
        }
        LazyVerticalGrid(
            GridCells.Adaptive(140.dp), Modifier.widthIn(max = Space.reading).fillMaxSize(), contentPadding = PaddingValues(start = Space.edge, end = Space.edge, bottom = Space.xl),
            verticalArrangement = Arrangement.spacedBy(Space.m), horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            item(key = "words", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    if (prints.any { it.sample }) SampleNotice(flights)
                    Text(tr("Drawn from each flight's real path and the sky along the way."), style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.muted)
                    if (traits.isNotEmpty()) Row(Modifier.selectableGroup().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(Space.s)) {
                        ChoiceChip(tr("All"), picked == null || picked !in traits, { picked = null })
                        for (t in traits) ChoiceChip(t.title, picked == t, { picked = if (picked == t) null else t }, icon = t.icon)
                    }
                }
            }
            items(shown, key = { it.flightId }) { p ->
                PrintFace(p, PrintFormat.Tile, state.settings.useMiles, Modifier.clip(Corner.inner).clickable(role = Role.Button) { nav.open(Screen.PrintOf(p.flightId)) })
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

/** One print, large, with what earned its traits. */
@Composable
fun PrintScreen(id: String, flights: FlightsModel, nav: Navigator) {
    val state by flights.state.collectAsState()
    val now by rememberNow(60_000)
    val f = state.flights.firstOrNull { it.id == id }?.takeIf { Print.isReady(it, now) }
    val print = remember(f, state.flights) { f?.let { printOf(it, state.flights) } }
    Column(Modifier.fillMaxSize().background(Keepsky.colors.sheet).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(print?.let { "${it.fromCode} \u2192 ${it.toCode}" } ?: tr("Keepsky print"), { nav.back() }, Modifier.widthIn(max = Space.reading))
        if (print == null) {
            if (state.loaded) EmptyState(Icons.Rounded.TravelExplore, tr("This flight isn't in your list"), tr("It may have been deleted. Your other flights are where you left them."))
            return@Column
        }
        Column(
            Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(horizontal = Space.edge).navigationBarsPadding().padding(bottom = Space.xl),
            Arrangement.spacedBy(Space.l),
        ) {
            PrintFace(print, PrintFormat.Card, state.settings.useMiles)
            Traits(print)
            PrintButtons(print, state.settings.useMiles)
        }
    }
}
