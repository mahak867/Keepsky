package app.keepsky.ui.flights

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightProblem
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.flight.Trip
import app.keepsky.core.flight.Fmt
import app.keepsky.core.geo.GlobeCamera
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.model.Flight
import app.keepsky.core.plan.PlanModel
import app.keepsky.core.travel.ConnectionPlan
import app.keepsky.ui.detail.FlightPane
import app.keepsky.ui.globe.Globe
import app.keepsky.ui.globe.GlobeState
import app.keepsky.ui.globe.rememberGlobeState
import app.keepsky.ui.keepsake.LocalFlightOpener
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.IconTap
import app.keepsky.ui.kit.JustRemoved
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.MapSheet
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.SampleBadge
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.Skeleton
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.TabTitle
import app.keepsky.ui.kit.flightScene
import app.keepsky.ui.kit.rememberMapSheetState
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.share.LocalSharing
import app.keepsky.ui.share.friendsAhead
import app.keepsky.ui.share.shareMessage
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.travel.AirportsRow
import app.keepsky.ui.theme.KeepskyColors
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Motion
import app.keepsky.ui.theme.Space
import app.keepsky.ui.travel.ConnectionRow
import app.keepsky.ui.update.UpdateNotice
import java.time.Instant

private const val PAST_SHOWN = 5
/** How much of the screen the resting sheet takes. */
private const val HOME_SHARE = 0.56f
private val TWO_PANES = 840.dp

@Composable
fun FlightsHome(flights: FlightsModel, plan: PlanModel, nav: Navigator, bottomInset: Dp, modifier: Modifier = Modifier, feedAvailable: Boolean = true) {
    val state by flights.state.collectAsState()
    val now by rememberNow(60_000)
    val home = remember(state.flights, now, state.settings.citizenship) { HomeList.of(state.flights, now, state.settings.citizenship) }
    val device = LocalDevice.current
    val pages by LocalSharing.current.pages.state.collectAsState()
    val opener = LocalFlightOpener.current
    val still = LocalReduceMotion.current
    var picked by rememberSaveable { mutableStateOf<String?>(null) }

    BoxWithConstraints(modifier.fillMaxSize().background(Keepsky.colors.sheet)) {
        val wide = maxWidth >= TWO_PANES
        val actions = remember(flights, nav, device, wide, feedAvailable, opener, still, pages, state.settings.displayName) {
            FlightActions(
                open = { f ->
                    val show = { nav.open(Screen.FlightDetail(f.id)) }
                    if (wide) picked = f.id else opener?.open(f.id, still, show) ?: show()
                },
                share = { device.shareText(shareMessage(it, now, pages.page(it.id, now), state.settings.displayName)) },
                post = if (feedAvailable) { f -> nav.open(Screen.NewPost(f.id)) } else null,
                setAlerts = { f, level -> flights.setAlerts(f.id, level) },
                delete = { f -> flights.remove(f.id); JustRemoved.flight = f; device.tap(Device.Tap.Warning) },
            )
        }
        if (wide) {
            val open = picked?.let(state::find) ?: home.featured ?: home.days.firstOrNull()?.flights?.firstOrNull() ?: home.past.firstOrNull()
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(400.dp).fillMaxHeight().statusBarsPadding()) {
                    val list = rememberLazyListState()
                    Column {
                        HomeHeader(state, now, flights, nav, Modifier.padding(top = Space.s))
                        FlightList(state, home, now, flights, nav, actions, list, bottomInset, selected = open?.id)
                    }
                    Undo(flights, bottomInset)
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Keepsky.colors.line))
                if (open != null) FlightPane(open, state, flights, plan, nav, feedAvailable, bottomInset, onBack = null, modifier = Modifier.weight(1f))
                else HomeGlobe(emptyList(), null, now, state.loaded, PaddingValues(0.dp), Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            val sheet = rememberMapSheetState()
            val list = rememberLazyListState()
            MapSheet(
                sheet, share = HOME_SHARE,
                map = { covered -> HomeGlobe(home.upcoming, home.featured, now, state.loaded, covered) },
                header = { HomeHeader(state, now, flights, nav) },
            ) { FlightList(state, home, now, flights, nav, actions, list, bottomInset, selected = null) }
            Undo(flights, bottomInset)
        }
    }
}

@Composable
private fun HomeGlobe(upcoming: List<Flight>, featured: Flight?, now: Instant, loaded: Boolean, covered: PaddingValues, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    fun view(f: Flight?) = GlobeCamera.fitting(f?.let { listOf(it.departure.airport.coord, it.arrival.airport.coord) }.orEmpty(), margin = 0.62)
    val globe = rememberGlobeState(view(featured))
    // Back to your flight when it changes, and when you ask for it.
    LaunchedEffect(featured?.routeKey) { if (loaded) globe.goTo(view(featured), animate = !reduce) }
    val scene = remember(upcoming, featured, now) { flightScene(upcoming, featured, now) }
    Box(modifier.fillMaxSize()) {
        Globe(
            globe, scene, if (upcoming.isEmpty()) tr("Globe") else trCount(upcoming.size, "Globe with %@ flight", "Globe with %@ flights"), now,
            Modifier.fillMaxSize(), covered, idle = loaded && upcoming.isEmpty(),
        )
        if (featured != null) Recenter(globe, view(featured), Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(Space.s))
    }
}

/** Shown once the globe has been moved by hand. */
@Composable
fun Recenter(globe: GlobeState, home: GlobeCamera, modifier: Modifier = Modifier) {
    var asked by remember { mutableStateOf(0) }
    val reduce = LocalReduceMotion.current
    LaunchedEffect(asked) { if (asked > 0) globe.goTo(home, animate = !reduce) }
    AnimatedVisibility(globe.touched, modifier) { IconTap(Icons.Rounded.CenterFocusStrong, tr("Show the whole route"), { asked++ }, onMap = true) }
}

@Composable
private fun HomeHeader(state: FlightsState, now: Instant, flights: FlightsModel, nav: Navigator, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    Column(modifier) {
        TabTitle(tr("My flights")) {
            // With no flights yet the page itself asks for the first one.
            if (state.flights.isNotEmpty()) IconTap(Icons.Rounded.Add, tr("Add a flight"), { nav.open(Screen.AddFlight) }, filled = true)
            if (state.refreshing) Box(Modifier.size(Space.touch).semantics { contentDescription = tr("Refreshing flights") }, Alignment.Center) {
                CircularProgressIndicator(Modifier.size(20.dp), color = c.sky, strokeWidth = 2.dp)
            } else if (state.flights.isNotEmpty()) IconTap(Icons.Rounded.Refresh, tr("Refresh flights"), flights::refresh)
            IconTap(Icons.Rounded.Settings, tr("Settings"), { nav.open(Screen.Settings) })
        }
        val checked = state.lastRefresh
        if (state.source.canLookUp && checked != null && state.flights.any { !it.isSample }) Text(
            "${state.source.name} · ${tr("Checked %@", Fmt.ago(checked, now))}",
            Modifier.padding(start = Space.edge, bottom = Space.s), style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
    }
}

@Composable
private fun FlightList(
    state: FlightsState, home: HomeList, now: Instant, flights: FlightsModel, nav: Navigator, actions: FlightActions, list: LazyListState, bottomInset: Dp, selected: String?,
) {
    var allPast by rememberSaveable { mutableStateOf(false) }
    // Only a flight added while the list is on screen makes an entrance.
    val known = remember(state.loaded) { state.flights.mapTo(mutableSetOf()) { it.id } }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = Space.edge, end = Space.edge, top = Space.xs, bottom = bottomInset + Space.xl)) {
        if (!state.loaded) { item { LoadingList() }; return@LazyColumn }
        // One item that is always there, and never without height: the list holds on to its first item, so a notice that
        // came in as an item of its own would stay out of sight above it.
        item(key = "notices") {
            Column(Modifier.heightIn(min = 1.dp)) {
                state.problem?.let { ProblemNotice(it, flights, nav, Modifier.padding(bottom = Space.m)) }
                UpdateNotice(Modifier.padding(bottom = Space.s))
                if (state.settings.sampleTrips && state.flights.any { it.isSample }) SampleNotice(flights, Modifier.padding(bottom = Space.s))
                else if (!state.settings.knowsHold && state.flights.isNotEmpty() && state.problem == null) HoldTip(flights, Modifier.padding(bottom = Space.s))
            }
        }

        if (state.flights.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    Icons.Rounded.FlightTakeoff, tr("No flights yet"), tr("Add a flight and Keepsky follows it for you: the gate, delays, where the plane is and when it lands."),
                    action = tr("Add a flight"), onAction = { nav.open(Screen.AddFlight) },
                    second = tr("Try a sample trip"), onSecond = { flights.updateSettings { it.copy(sampleTrips = true) } },
                )
            }
            friends(state, now, actions, known, selected, nav)
            return@LazyColumn
        }
        val lead = home.featured
        if (lead != null) item(key = "next") { NextUpCard(lead, now, { actions.open(lead) }, connection = home.connections[lead.id]) }
        else if (home.days.isEmpty()) item(key = "nothing") { NothingAhead(nav) }

        val trips = Trip.all(state.flights, state.settings.trips).filter { it.legs.size > 1 && !it.isPast(now) }
        if (trips.isNotEmpty()) item(key = "trips") { TripRows(trips.take(3), Modifier.padding(top = Space.m)) { nav.open(Screen.Trip(it.id)) } }

        for (day in home.days) flightGroup(day.key, day.title, day.flights, now, actions, known, selected, home.connections)
        item(key = "airports") { AirportsRow(state, now, Modifier.padding(top = Space.m)) { nav.open(Screen.Airports) } }
        friends(state, now, actions, known, selected, nav)
        if (home.past.isNotEmpty()) {
            val shown = if (allPast) home.past else home.past.take(PAST_SHOWN)
            flightGroup("past", tr("Past flights"), shown, now, actions, known, selected)
            if (home.past.size > PAST_SHOWN) item(key = "more") {
                SoftButton(tr(if (allPast) "Show less" else "Show all %@", home.past.size), { allPast = !allPast }, Modifier.fillMaxWidth().padding(top = Space.m))
            }
        }
    }
}

/** What people shared with you by link, after your own and with their names on it. */
private fun LazyListScope.friends(state: FlightsState, now: Instant, actions: FlightActions, known: MutableSet<String>, selected: String?, nav: Navigator) {
    val ahead = state.friendsAhead(now)
    if (ahead.isEmpty()) return
    flightGroup("friends", tr("Friends' flights"), ahead, now, actions, known, selected) { PillButton(tr("People"), { nav.open(Screen.FriendFlights) }, quiet = true, description = tr("People whose flights you follow")) }
}

private fun LazyListScope.flightGroup(
    key: String, title: String, flights: List<Flight>, now: Instant, actions: FlightActions, known: MutableSet<String>, selected: String?, connections: Map<String, ConnectionPlan> = emptyMap(),
    trailing: @Composable RowScope.() -> Unit = {},
) {
    item(key = "title/$key") { SectionTitle(title, Modifier.padding(start = Space.xs, top = Space.xl, bottom = Space.s), trailing = trailing) }
    items(flights.size, key = { flights[it].id }, contentType = { "flight" }) { i ->
        val f = flights[i]
        val connection = connections[f.id]
        Entrance(f.id, known) {
            Column(Modifier.clip20(i, flights.size)) {
                FlightRow(f, now, actions, divided = i < flights.lastIndex && connection == null, selected = f.id == selected)
                if (connection != null) ConnectionRow(
                    connection,
                    Modifier.background(Keepsky.colors.card).hairline(i < flights.lastIndex, Keepsky.colors.line, start = 68.dp).padding(start = 68.dp, end = Space.l, bottom = Space.xs),
                    onOpen = { actions.open(connection.next) },
                )
            }
        }
    }
}

@Composable
private fun Entrance(id: String, known: MutableSet<String>, content: @Composable () -> Unit) {
    val reduce = LocalReduceMotion.current
    val shown = remember(id) { MutableTransitionState(id in known).apply { targetState = true } }
    known += id
    AnimatedVisibility(shown, enter = fadeIn(Motion.smooth(reduce)) + expandVertically(Motion.smooth(reduce))) { content() }
}

@Composable
private fun ProblemNotice(problem: FlightProblem, flights: FlightsModel, nav: Navigator, modifier: Modifier) {
    val later = problem.kind == FlightProblem.Kind.Off || problem.until != null
    Notice(
        problem.message, modifier, offline = problem.kind == FlightProblem.Kind.Offline,
        action = if (later) tr("Open") else tr("Try again"), onAction = { if (later) nav.open(Screen.FlightData) else flights.refresh() },
    )
}

@Composable
fun SampleNotice(flights: FlightsModel, modifier: Modifier = Modifier) {
    val words = @Composable { m: Modifier -> Text(tr("Made-up trips to try out."), m, style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.muted) }
    val big = LocalDensity.current.fontScale >= 1.4f
    Column(modifier.fillMaxWidth()) {
        if (big) words(Modifier)
        Row(Modifier.fillMaxWidth().heightIn(min = Space.touch), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            SampleBadge()
            if (big) Spacer(Modifier.weight(1f)) else words(Modifier.weight(1f))
            PillButton(tr("Turn off"), { flights.updateSettings { it.copy(sampleTrips = false) } }, quiet = true, description = tr("Turn off sample trips"))
        }
    }
}

/** Said once: nothing on a row shows that it can be held. */
@Composable
private fun HoldTip(flights: FlightsModel, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().clip(Corner.inner).background(Keepsky.colors.raised).padding(start = 14.dp, top = Space.xs, bottom = Space.xs), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Icon(Icons.Rounded.TouchApp, null, Modifier.size(20.dp), tint = Keepsky.colors.route)
    Column(Modifier.weight(1f).padding(vertical = Space.xs)) {
        Text(tr("Touch and hold a flight"), style = MaterialTheme.typography.titleSmall, color = Keepsky.colors.ink)
        Text(tr("Share it, choose its alerts or delete it."), style = MaterialTheme.typography.bodySmall, color = Keepsky.colors.muted)
    }
    IconTap(Icons.Rounded.Close, tr("Close the tip"), { flights.updateSettings { it.copy(knowsHold = true) } }, tint = Keepsky.colors.muted)
}

@Composable
private fun NothingAhead(nav: Navigator) {
    Column(Modifier.fillMaxWidth().padding(vertical = Space.l), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Text(tr("No upcoming flights"), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Keepsky.colors.ink)
        Text(tr("Add the next one and it shows here with its gate and a countdown."), style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.muted)
        SoftButton(tr("Add a flight"), { nav.open(Screen.AddFlight) }, icon = Icons.Rounded.Add)
    }
}

@Composable
private fun LoadingList() {
    Column(Modifier.semantics { contentDescription = tr("Loading") }, verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Skeleton(Modifier.fillMaxWidth().height(236.dp), Corner.card)
        Spacer(Modifier.height(Space.s))
        repeat(3) { Skeleton(Modifier.fillMaxWidth().height(84.dp)) }
    }
}

/** The offer to undo a delete, just above the dock. */
@Composable
private fun Undo(flights: FlightsModel, bottomInset: Dp) {
    val c = Keepsky.colors
    val messages = remember { SnackbarHostState() }
    val removed = JustRemoved.flight
    LaunchedEffect(removed) {
        if (removed == null) return@LaunchedEffect
        val answer = messages.showSnackbar(tr("%@ removed", removed.number), tr("Undo"), duration = SnackbarDuration.Long)
        if (answer == SnackbarResult.ActionPerformed) flights.restore(removed)
        if (JustRemoved.flight == removed) JustRemoved.flight = null
    }
    Column(Modifier.fillMaxSize().padding(bottom = bottomInset), Arrangement.Bottom, Alignment.End) {
        SnackbarHost(messages) { Snackbar(it, containerColor = c.ink, contentColor = c.ground, actionColor = if (c.isDark) c.routeFill else KeepskyColors.Dark.sky, shape = Corner.inner) }
    }
}
