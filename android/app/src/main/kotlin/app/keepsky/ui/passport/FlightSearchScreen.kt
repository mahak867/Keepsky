package app.keepsky.ui.passport

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Fmt
import app.keepsky.core.geo.distanceKm
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.model.Flight
import app.keepsky.core.passport.FlightSearch
import app.keepsky.ui.flights.clip20
import app.keepsky.ui.flights.hairline
import app.keepsky.ui.kit.AirlineTile
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.Field
import app.keepsky.ui.kit.IconTap
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.SampleBadge
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.kit.routeName
import app.keepsky.ui.kit.spokenFlight
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import java.time.Instant

/** Finds flights in plain words, on the phone alone. Your notes and seats are searched too. */
@Composable
fun FlightSearchScreen(flights: FlightsModel, nav: Navigator) {
    val c = Keepsky.colors
    val state by flights.state.collectAsState()
    val now by rememberNow(60_000)
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    val found = remember(query, state.flights, now) { FlightSearch.run(query, state.flights, now) }
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isEmpty()) runCatching { start.requestFocus() } }

    Column(Modifier.fillMaxSize().background(c.sheet).statusBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(tr("Find a flight"), { nav.back() }, Modifier.widthIn(max = Space.reading))
        Field(
            tr("Try “longest flight this year” or “to Tokyo”"), query, { query = it.take(100) }, Modifier.widthIn(max = Space.reading).padding(horizontal = Space.edge).focusRequester(start), hint = tr("City, number or words"),
            options = KeyboardOptions(imeAction = ImeAction.Search), actions = KeyboardActions(onSearch = { focus.clearFocus() }),
            trailing = if (query.isEmpty()) null else { { IconTap(Icons.Rounded.Close, tr("Clear search"), { query = "" }, tint = c.muted) } },
        )
        if (query.isBlank()) Ideas(state.flights) { query = it; focus.clearFocus() }
        LazyColumn(
            Modifier.widthIn(max = Space.reading).weight(1f).fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(start = Space.edge, end = Space.edge, top = Space.m, bottom = Space.xl),
        ) {
            if (found.flights.isEmpty()) item(key = "none") {
                EmptyState(Icons.Rounded.SearchOff, tr("No flights match."), if (state.flights.isEmpty()) tr("Your flights show up here once you add them.") else found.explanation)
            } else {
                item(key = "said") {
                    Text(
                        "${found.explanation} · ${trCount(found.flights.size, "%@ flight", "%@ flights")}",
                        Modifier.padding(start = Space.xs, bottom = Space.s).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = c.muted,
                    )
                }
                items(found.flights.size, key = { found.flights[it].id }) { i ->
                    FoundRow(found.flights[i], now, state.settings.useMiles, Modifier.clip20(i, found.flights.size).background(c.card).hairline(i < found.flights.lastIndex, c.line, start = 68.dp)) {
                        nav.open(Screen.FlightDetail(found.flights[i].id))
                    }
                }
            }
        }
    }
}

/** Searches that find something in this logbook. The search reads English words, as on the iPhone, so those are what a tap types. */
@Composable
private fun Ideas(flights: List<Flight>, onPick: (String) -> Unit) {
    val home = remember(flights) { flights.flatMap { listOf(it.departure.airport.city, it.arrival.airport.city) }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key }
    val ideas = remember(flights) {
        listOfNotNull(
            "longest flight" to tr("longest flight"), "this year" to tr("this year"), home?.let { "to $it" to tr("to %@", it) }, "delayed" to tr("delayed"), "night" to tr("night"),
        ).filter { (words, _) -> FlightSearch.run(words, flights, Instant.now()).flights.isNotEmpty() }
    }
    if (ideas.isNotEmpty()) LazyRow(Modifier.widthIn(max = Space.reading).padding(top = Space.s), contentPadding = PaddingValues(horizontal = Space.edge), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        items(ideas.size) { i -> PillButton(ideas[i].second, { onPick(ideas[i].first) }, quiet = true) }
    }
}

@Composable
private fun FoundRow(f: Flight, now: Instant, miles: Boolean, modifier: Modifier, onOpen: () -> Unit) {
    val c = Keepsky.colors
    val big = LocalDensity.current.fontScale >= 1.4f
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = tr("Open flight"), onClick = onOpen).semantics(mergeDescendants = true) { contentDescription = spokenFlight(f, now) }
            .heightIn(min = 64.dp).padding(horizontal = Space.l, vertical = Space.m),
        horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!big) AirlineTile(f.airlineIata)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(routeName(f), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
            Text("${f.number} · ${Fmt.dayYear(f.departure.best, f.departure.airport.zone)}", style = MaterialTheme.typography.bodyMedium, color = c.muted)
            Text(Fmt.distance(f.distanceKm, miles), style = MaterialTheme.typography.bodySmall, color = c.muted)
            if (big && f.isSample) SampleBadge()
        }
        if (!big && f.isSample) SampleBadge()
    }
}
