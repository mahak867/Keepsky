package app.keepsky.ui.keepsake

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CropPortrait
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.keepsake.Period
import app.keepsky.core.keepsake.Print
import app.keepsky.core.keepsake.YearStory
import app.keepsky.core.model.Flight
import app.keepsky.ui.kit.ChoiceChip
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.LocalClock
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.SwitchRow
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.LocalDisplayFont
import app.keepsky.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant

/** Passport's way to the keepsakes. [year] is the one chosen there, or null for all time. Needs a finished flight. */
@Composable
fun Keepsakes(flights: List<Flight>, year: Int?, years: List<Int>, nav: Navigator, modifier: Modifier = Modifier) {
    val now by rememberNow(60_000)
    val story = year ?: years.firstOrNull() ?: return
    val prints = remember(flights, now) { Print.count(flights, now) }
    RowGroup(modifier) {
        LinkRow(tr("Year in review"), { nav.open(Screen.YearReview(story)) }, icon = Icons.Rounded.AutoAwesome, detail = tr("Your year in the air"), value = story.toString())
        LinkRow(tr("Year card"), { nav.open(Screen.YearCard(year)) }, icon = Icons.Rounded.CropPortrait, detail = tr("One picture to keep or share"))
        LinkRow(tr("Sticker"), { nav.open(Screen.Sticker(year)) }, icon = Icons.Rounded.Route, detail = tr("Your routes, to put on a photo"))
        LinkRow(tr("Keepsky Prints"), { nav.open(Screen.Prints) }, icon = Icons.Rounded.Gesture, detail = tr("%@ in your collection", prints))
    }
}

private fun factsOf(year: Int?, flights: List<Flight>, now: Instant, miles: Boolean, hideDates: Boolean): YearCardFacts? {
    val story = if (year == null) YearStory.allTime(flights, now) else YearStory.of(year, flights, now)
    val recap = story.recap(miles) ?: return null
    val book = story.book
    val first = book.flights.minBy { it.departure.scheduled }
    val last = book.flights.maxBy { it.departure.scheduled }
    return YearCardFacts(
        title = year?.toString() ?: tr("All time"), flights = book.flights, recap = recap, count = trCount(book.count, "%@ flight", "%@ flights"),
        period = Period.label(first.departure.scheduled, last.departure.scheduled, hideDates, first.departure.airport.zone, last.departure.airport.zone), sample = book.isSample,
    )
}

/** The year on one picture, in either look, with a choice to leave the days off it. */
@Composable
fun YearCardScreen(year: Int?, flights: FlightsModel, nav: Navigator) {
    val state by flights.state.collectAsState()
    val clock = LocalClock.current
    var light by rememberSaveable { mutableStateOf(false) }
    var hideDates by rememberSaveable { mutableStateOf(true) }
    val facts = remember(state.flights, state.settings.useMiles, year, hideDates) { factsOf(year, state.flights, clock(), state.settings.useMiles, hideDates) }
    val look = remember(light) { PictureLook(!light) }
    val c = Keepsky.colors
    Column(Modifier.fillMaxSize().background(c.sheet).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(tr("Year card"), { nav.back() }, Modifier.widthIn(max = Space.reading))
        if (facts == null) {
            if (state.loaded) EmptyState(Icons.Rounded.CropPortrait, tr("No flights this year yet."), tr("Complete a flight and you can share a card of your year."))
            return@Column
        }
        // The very picture that is shared, made off the screen's thread.
        val resolver = LocalFontFamilyResolver.current
        val display = LocalDisplayFont.current
        val picture by produceState<ImageBitmap?>(null, facts, look) {
            value = withContext(Dispatchers.Default) { runCatching { yearCardPicture(facts, look, Letters(resolver, display)) }.getOrNull() } ?: value
        }
        Column(
            Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(horizontal = Space.edge).navigationBarsPadding().padding(bottom = Space.xl),
            Arrangement.spacedBy(Space.l), Alignment.CenterHorizontally,
        ) {
            Box(Modifier.widthIn(max = 280.dp).fillMaxWidth().aspectRatio(9f / 16f).clip(Corner.card).background(look.ground).border(1.dp, c.line, Corner.card).semantics { contentDescription = facts.spoken; role = Role.Image }) {
                picture?.let { Image(it, null, Modifier.fillMaxSize()) }
            }
            Row(Modifier.selectableGroup().semantics { contentDescription = tr("Card appearance") }, Arrangement.spacedBy(Space.s)) {
                ChoiceChip(tr("Dark"), !light, { light = false })
                ChoiceChip(tr("Light"), light, { light = true })
            }
            RowGroup {
                SwitchRow(
                    tr("Hide exact dates"), hideDates, { hideDates = it },
                    detail = if (hideDates) tr("The card shows only the months and year of your flights.") else tr("The card shows the first and last day you flew."),
                )
            }
            PictureButtons(tr("Share year card"), "Keepsky-${year ?: "all-time"}") { yearCardPicture(facts, look, it) }
            Text(tr("Made on this phone from your own flights. No names, seats or booking codes on it."), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}
