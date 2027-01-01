package app.keepsky.ui.travel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.AlternateFlights
import app.keepsky.core.flight.BoardAnswer
import app.keepsky.core.flight.BoardRow
import app.keepsky.core.flight.FlightProblem
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.weather.AirportState
import app.keepsky.core.weather.FaaProgram
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.Field
import app.keepsky.ui.kit.IconTap
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

private const val BOARD_SHOWN = 12

private val AirportState.icon get() = when (level) { AirportState.Level.Unknown -> Icons.Rounded.Info; AirportState.Level.Fine -> Icons.Rounded.CheckCircle; AirportState.Level.Slow -> Icons.Rounded.Warning; AirportState.Level.Stopped -> Icons.Rounded.Error }
private val AirportState.tint
    @Composable get() = Keepsky.colors.let { when (level) { AirportState.Level.Unknown -> it.muted; AirportState.Level.Fine -> it.ok; AirportState.Level.Slow -> it.warn; AirportState.Level.Stopped -> it.bad } }

/** The door to your airports, with their codes. */
@Composable
fun AirportsRow(state: FlightsState, now: Instant, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val codes = AirportState.yours(state.settings.airports, state.flights, now)
    RowGroup(modifier) {
        LinkRow(tr("Airports"), onOpen, icon = Icons.Rounded.LocationCity, detail = if (codes.isEmpty()) tr("Weather, delays and departures") else codes.take(5).joinToString(" · ") + if (codes.size > 5) " …" else "")
    }
}

@Composable
private fun Page(title: String, nav: Navigator, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().background(Keepsky.colors.sheet).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(title, { nav.back() }, Modifier.widthIn(max = Space.reading), actions = actions)
        Column(
            Modifier.widthIn(max = Space.reading).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(start = Space.edge, end = Space.edge, top = Space.s, bottom = Space.xl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Space.m), content = content,
        )
    }

/** Your airports and how each is doing, any other you look up, and who the FAA is holding flights for. */
@Composable
fun AirportsScreen(flights: FlightsModel, nav: Navigator) {
    val c = Keepsky.colors
    val state by flights.state.collectAsState()
    val now by rememberNow(30_000)
    val skies = LocalSkies.current
    var query by rememberSaveable { mutableStateOf("") }
    val holds by produceState<List<FaaProgram>?>(emptyList(), now.epochSecond / 600) { value = skies?.holds() }
    fun open(a: Airport) = nav.open(Screen.AirportPage(a.code))
    Page(tr("Airports"), nav) {
        Field(tr("Find an airport"), query, { query = it.take(40) }, hint = tr("Code, city or name"), showLabel = false, options = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Search))
        if (query.isNotBlank()) {
            val found = remember(query) { flights.searchAirports(query, 12) }
            if (found.isEmpty()) Text(tr("No airport matches “%@”.", query.trim()), Modifier.padding(Space.xs).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = c.muted)
            else RowGroup { for (a in found) LinkRow("${a.code}  ${a.place}", { open(a) }, detail = listOf(a.name, a.country).filter { it.isNotEmpty() && it != a.place }.joinToString(" · ")) }
            return@Page
        }
        val yours = AirportState.yours(state.settings.airports, state.flights, now).mapNotNull(flights::airport)
        if (yours.isEmpty()) EmptyState(Icons.Rounded.LocationCity, tr("No airports yet"), tr("The airports on your flights appear here, along with any you star. Search for one to start."))
        else {
            SectionTitle(tr("Your airports"), Modifier.padding(start = Space.xs, top = Space.xs))
            RowGroup { for (a in yours) AirportRow(a, now) { open(a) } }
            if (state.settings.airports.isEmpty()) Text(tr("Open an airport and tap the star to keep it here."), Modifier.padding(horizontal = Space.xs), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        if (skies != null) {
            SectionTitle(tr("US air traffic control (FAA)"), Modifier.padding(start = Space.xs, top = Space.s))
            val list = holds
            when {
                list == null -> Text(tr("The FAA didn't answer. That is not the same as no delays."), Modifier.padding(horizontal = Space.xs), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                list.isEmpty() -> Text(tr("No ground stops or delay programs right now"), Modifier.padding(horizontal = Space.xs), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                else -> RowGroup {
                    for (p in list) {
                        val known = flights.airport(p.airport)
                        LinkRow("${p.airport}${known?.let { "  " + it.place }.orEmpty()}", { known?.let(::open) }, icon = AirportState.of(null, listOf(p)).icon, tint = AirportState.of(null, listOf(p)).tint, detail = p.plain, arrow = known != null)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AirportRow(a: Airport, now: Instant, onOpen: () -> Unit) {
    val c = Keepsky.colors
    val look = rememberLook(a, now)
    val how = look?.let { AirportState.of(it.weather, it.holds) }
    val time = Fmt.time(now, a.zone)
    FlowRow(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).heightIn(min = 64.dp).padding(horizontal = Space.l, vertical = Space.s),
        Arrangement.SpaceBetween, Arrangement.Center,
    ) {
        Column(Modifier.widthIn(max = 230.dp), Arrangement.spacedBy(2.dp)) {
            Text("${a.code}  ${a.place}", style = MaterialTheme.typography.titleMedium, color = c.ink)
            if (how != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(how.icon, null, Modifier.padding(top = 1.dp).size(16.dp), tint = how.tint)
                Text(how.words, style = MaterialTheme.typography.bodyMedium, color = c.muted)
            } else if (LocalSkies.current != null) Text(tr("Loading weather…"), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(time, style = Keepsky.type.figure, color = c.ink)
            Text(tr("Local time"), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}

/** One airport: its weather and hold-ups now and in the hours ahead, and what leaves it. */
@Composable
fun AirportScreen(code: String, flights: FlightsModel, nav: Navigator) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val state by flights.state.collectAsState()
    val now by rememberNow(30_000)
    val a = flights.airport(code)
    if (a == null) { Page(code, nav) { EmptyState(Icons.Rounded.LocationCity, tr("Keepsky doesn't know this airport."), "") }; return }
    val starred = a.code in state.settings.airports
    Page("${a.code} · ${a.place}", nav, {
        IconTap(if (starred) Icons.Rounded.Star else Icons.Rounded.StarBorder, tr(if (starred) "Take the star off %@" else "Star %@", a.code), {
            flights.updateSettings { it.copy(airports = if (starred) it.airports - a.code else it.airports + a.code) }
            device.tap()
        }, tint = if (starred) c.route else c.ink)
    }) {
        KeepskyCard {
            Text(a.name, style = MaterialTheme.typography.titleMedium, color = c.ink)
            Text("${Fmt.time(now, a.zone)} · ${Fmt.day(now, a.zone)}", style = Keepsky.type.time, color = c.ink)
            PillButton(tr("Open in maps"), { device.openMap(a.coord, a.name) }, icon = Icons.Rounded.Map)
        }
        if (LocalSkies.current != null) {
            KeepskyCard {
                SectionTitle(tr("Right now"))
                Conditions(a, now)
            }
            KeepskyCard {
                SectionTitle(tr("Weather outlook"))
                Outlook(a, null, tr("The next 30 hours"), now)
            }
        }
        Departures(a, now, state, flights)
    }
}

@Composable
private fun Departures(a: Airport, now: Instant, state: FlightsState, flights: FlightsModel) {
    val c = Keepsky.colors
    val scope = rememberCoroutineScope()
    var answer by remember(a.code) { mutableStateOf<BoardAnswer?>(null) }
    var busy by remember(a.code) { mutableStateOf(false) }
    var all by rememberSaveable(a.code) { mutableStateOf(false) }
    KeepskyCard {
        SectionTitle(tr("Departures"))
        when (val b = answer) {
            is BoardAnswer.Found -> {
                val rows = b.rows.filter { it.best > now - Duration.ofMinutes(5) }.sortedBy { it.best }.distinctBy { it.scheduled to it.to.code }
                if (rows.isEmpty()) Text(tr("Nothing leaves in the next %@ hours.", AlternateFlights.SEARCH_HOURS), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = c.muted)
                for (r in if (all) rows else rows.take(BOARD_SHOWN)) Leaving(r, a)
                if (!all && rows.size > BOARD_SHOWN) SoftButton(tr("Show all %@", rows.size), { all = true }, Modifier.fillMaxWidth())
            }
            else -> {
                Text(
                    if (state.source.canLookUp) tr("What leaves %@ in the next %@ hours, with gates and delays.", a.code, AlternateFlights.SEARCH_HOURS) else tr("Departures appear here once flight lookups are on."),
                    style = MaterialTheme.typography.bodyMedium, color = c.muted,
                )
                if (b is BoardAnswer.Failed) Notice(
                    if (b.problem.kind == FlightProblem.Kind.Server) tr("Couldn't load the departures board. Try again in a minute.") else b.problem.message,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, offline = b.problem.kind == FlightProblem.Kind.Offline,
                )
                if (state.source.canLookUp) SoftButton(tr("Show departures"), {
                    busy = true
                    scope.launch { try { answer = flights.board(a) } finally { busy = false } }
                }, Modifier.fillMaxWidth(), busy = busy)
            }
        }
    }
}

@Composable
private fun Leaving(r: BoardRow, a: Airport) {
    val c = Keepsky.colors
    val late = r.revised?.let { Duration.between(r.scheduled, it).toMinutes() >= 15 } == true
    val time = Fmt.time(r.best, a.zone)
    val about = listOfNotNull(r.number, r.airline.ifEmpty { null }, r.gate?.let { tr("Gate %@", it) }).joinToString(" · ")
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clearAndSetSemantics { contentDescription = listOf(time, r.to.place, about, r.statusLabel).filter { it.isNotEmpty() }.joinToString(", ") }, Arrangement.spacedBy(Space.l), Alignment.CenterVertically) {
        Text(time, style = Keepsky.type.figure, color = if (late) c.warn else c.ink, maxLines = 1)
        Column(Modifier.weight(1f)) {
            Text(r.to.place, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
            Text(about, style = MaterialTheme.typography.bodySmall, color = c.muted)
            if (r.statusLabel.isNotEmpty() && r.status.lowercase() != "expected") Text(r.statusLabel, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = if (late) c.warn else c.muted)
        }
    }
}
