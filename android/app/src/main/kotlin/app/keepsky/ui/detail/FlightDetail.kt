package app.keepsky.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.AlternateFlights
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.FlightProblem
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.geo.GlobeCamera
import app.keepsky.core.i18n.tr
import app.keepsky.core.keepsake.Print
import app.keepsky.core.keepsake.WindowLight
import app.keepsky.core.keepsake.WindowOpening
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import app.keepsky.core.plan.PlanModel
import app.keepsky.ui.flights.Recenter
import app.keepsky.ui.globe.Globe
import app.keepsky.ui.globe.rememberGlobeState
import app.keepsky.ui.keepsake.CabinWindow
import app.keepsky.ui.keepsake.DETAILS_SHARE
import app.keepsky.ui.keepsake.PassCard
import app.keepsky.ui.keepsake.PrintCard
import app.keepsky.ui.keepsake.WindowBackdrop
import app.keepsky.ui.keepsake.glowOf
import app.keepsky.ui.keepsake.rememberOpening
import app.keepsky.ui.keepsake.windowFits
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.IconTap
import app.keepsky.ui.kit.JustRemoved
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.MapSheet
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.flightScene
import app.keepsky.ui.kit.rememberMapSheetState
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.kit.routeName
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.kit.Glyph
import app.keepsky.ui.share.AlternatesCard
import app.keepsky.ui.share.LivePageRow
import app.keepsky.ui.share.LocalSharing
import app.keepsky.ui.share.SharedBy
import app.keepsky.ui.share.hasLivePage
import app.keepsky.ui.share.shareMessage
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Space
import app.keepsky.ui.travel.RightsCard
import app.keepsky.ui.travel.travelFirst
import app.keepsky.ui.travel.travelLater
import kotlinx.coroutines.launch
import java.time.Instant

@Composable
fun FlightDetailScreen(id: String, flights: FlightsModel, plan: PlanModel, feedAvailable: Boolean, nav: Navigator) {
    val state by flights.state.collectAsState()
    // A flight just deleted stays drawn while its screen slides away.
    var last by remember(id) { mutableStateOf<Flight?>(null) }
    val f = state.find(id) ?: last
    LaunchedEffect(f) { last = f }
    if (f != null) FlightPane(f, state, flights, plan, nav, feedAvailable, bottomInset = 0.dp, onBack = { nav.back() })
    else Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenBar(tr("Flight"), { nav.back() })
        if (state.loaded) EmptyState(
            Icons.Rounded.TravelExplore, tr("This flight isn't in your list"), tr("It may have been deleted. Your other flights are where you left them."),
            Modifier.padding(top = Space.xl), action = tr("My flights"), onAction = { nav.back() },
        )
    }
}

private enum class Card { Trouble, RightNow, Changes, Forecast, Plane, Timeline, Yours, Alerts }

/** The cards a flight has now, the ones you need first on top. */
private fun cards(f: Flight, now: Instant): List<Card> {
    val phase = FlightClock.phase(f, now)
    val changes = Card.Changes.takeIf { f.events.any { it.kind != EventKind.Added } }
    // Nobody knows anything about the plane of a flight typed by hand.
    val plane = Card.Plane.takeIf { f.source != FlightSource.Manual }
    val forecast = Card.Forecast.takeIf { f.source != FlightSource.Manual && !phase.hasDeparted }
    return (when (phase) {
        FlightPhase.Cancelled, FlightPhase.Diverted -> listOf(Card.Trouble, changes, Card.Yours, plane)
        FlightPhase.EnRoute -> listOf(Card.RightNow, Card.Timeline, changes, Card.Yours, plane)
        FlightPhase.Landed, FlightPhase.Arrived -> listOf(Card.Timeline, Card.Yours, plane, changes)
        FlightPhase.Boarding, FlightPhase.GateClosed, FlightPhase.TaxiOut -> listOf(Card.Yours, changes, Card.Timeline, forecast, plane)
        else -> listOf(changes, forecast, plane, Card.Yours, Card.Timeline)
    }.filterNotNull() + listOfNotNull(Card.Alerts.takeIf { phase != FlightPhase.Arrived })).filter { !f.isFriend || it != Card.Yours && it != Card.Alerts }
}

/** The flight's pass, and its print once it is over. */
private fun LazyListScope.keepsakes(f: Flight, state: FlightsState, flights: FlightsModel, now: Instant, nav: Navigator) {
    item(key = "pass") { PassCard(f, now) { nav.open(Screen.Pass(f.id)) } }
    if (Print.isReady(f, now)) item(key = "print") { PrintCard(f, state.flights, now, state.settings.useMiles, state.settings.printsSeen) { id -> flights.updateSettings { it.copy(printsSeen = it.printsSeen + id) } } }
}

/** One flight over its route on the globe: a screen of its own on a phone, the right half on a tablet. */
@Composable
fun FlightPane(
    f: Flight, state: FlightsState, flights: FlightsModel, plan: PlanModel, nav: Navigator, feedAvailable: Boolean, bottomInset: Dp, onBack: (() -> Unit)?, modifier: Modifier = Modifier,
) {
    val now by rememberNow(15_000)
    val planState by plan.state.collectAsState()
    val device = LocalDevice.current
    val pages by LocalSharing.current.pages.state.collectAsState()
    val live = hasLivePage(f, now)
    val scope = rememberCoroutineScope()
    val reduce = LocalReduceMotion.current
    val sheet = rememberMapSheetState()
    val view = GlobeCamera.fitting(listOfNotNull(f.departure.airport, f.arrival.airport, f.divertedTo).map { it.coord }, margin = 0.68)
    val globe = rememberGlobeState(view)
    LaunchedEffect(f.id, f.divertedTo?.code) { globe.goTo(view, animate = !reduce) }
    var checking by remember(f.id) { mutableStateOf(false) }
    val premium = { nav.open(Screen.Premium) }
    // The window heads the page and the map is a button away. Beside the list, the map stays and the window is a card.
    var showsMap by rememberSaveable(f.id) { mutableStateOf(false) }
    val opening by rememberOpening(f.id)
    val weather = rememberMapWeather(f, now)
    var noWeather by rememberSaveable { mutableStateOf(false) }
    val light = remember(f, now) { WindowLight.of(f, now) }

    // The globe draws past its own edges, and a list may be beside this.
    BoxWithConstraints(modifier.clipToBounds()) {
    val fits = onBack != null && windowFits(maxWidth, maxHeight, maxHeight * DETAILS_SHARE)
    val window = fits && !showsMap
    MapSheet(
        sheet, share = DETAILS_SHARE, wash = glowOf(light).copy(alpha = if (Keepsky.colors.isDark) 0.05f else 0.12f),
        sheet = Modifier.graphicsLayer {
            alpha = WindowOpening.details(opening.toDouble()).toFloat()
            translationY = 14.dp.toPx() * (1 - WindowOpening.grown(opening.toDouble()).toFloat())
        },
        map = { covered ->
            if (window) { WindowBackdrop(f, now, covered.calculateBottomPadding(), { opening }); return@MapSheet }
            val scene = remember(f, now) { flightScene(listOf(f), f, now) }
            Globe(globe, scene, tr("Map of %@", routeName(f)), now, Modifier.fillMaxSize(), covered)
            if (weather != null && !noWeather) MapWeatherPane(weather, !sheet.isFull, Modifier.fillMaxSize())
        },
        bar = {
            Row(Modifier.fillMaxWidth().padding(Space.xs), horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) IconTap(Glyph.Back, tr("Back"), onBack, onMap = true)
                Box(Modifier.weight(1f).padding(start = if (onBack == null) Space.m else 0.dp)) { if (!window) PositionBadge(f, now) }
                if (!window) Recenter(globe, view)
                if (feedAvailable && !f.isFriend) IconTap(Icons.Rounded.AddAPhoto, tr("Post to feed"), { nav.open(Screen.NewPost(f.id)) }, onMap = true)
                IconTap(Icons.Rounded.Share, tr("Share flight"), { device.shareText(shareMessage(f, now, pages.page(f.id, now), state.settings.displayName)) }, onMap = true)
            }
            if (weather != null && !window) MapWeatherChip(weather, now, noWeather, { noWeather = !noWeather; device.tap() }, Modifier.align(Alignment.BottomStart).padding(start = if (fits) Space.s + Space.touch + Space.xs else Space.m, end = Space.m, bottom = this@BoxWithConstraints.maxHeight * DETAILS_SHARE + Space.xs))
            if (fits) IconTap(
                if (showsMap) Icons.Rounded.WbTwilight else Icons.Rounded.Map, tr(if (showsMap) "Show the window" else "Show the map"), { showsMap = !showsMap; device.tap() },
                Modifier.align(Alignment.BottomStart).padding(start = Space.s, bottom = this@BoxWithConstraints.maxHeight * DETAILS_SHARE + Space.xs), onMap = true,
            )
        },
        header = { FlightName(f, now) },
    ) {
        val list = remember(f.id) { LazyListState() }
        LazyColumn(
            Modifier.fillMaxSize().imePadding(), list,
            contentPadding = PaddingValues(start = Space.edge, end = Space.edge, bottom = bottomInset + Space.xl), verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            if (onBack == null) item(key = "window") { CabinWindow(f, now, Modifier.padding(bottom = Space.xs)) }
            item(key = "lead") { FlightLead(f, now, Modifier.padding(bottom = Space.xs)) }
            // Only what went wrong with this flight; the list of flights shows the rest.
            state.problem?.takeIf { !f.isSample && f.source == FlightSource.Live }?.let { p ->
                item(key = "problem") { Notice(p.message, offline = p.kind == FlightProblem.Kind.Offline) }
            }
            f.friendName?.let { item(key = "whose") { SharedBy(it, nav) } }
            travelFirst(f, now, state, flights, nav)
            val shown = cards(f, now)
            // What went wrong comes before the keepsakes.
            if (shown.first() != Card.Trouble) keepsakes(f, state, flights, now, nav)
            for (card in shown) item(key = card) {
                when (card) {
                    Card.Trouble -> Column(verticalArrangement = Arrangement.spacedBy(Space.m)) { TroubleCard(f); RightsCard(f); if (AlternateFlights.applies(f, f.phase)) AlternatesCard(f, now, flights) }
                    Card.RightNow -> RightNowCard(f, now, state.settings.useMiles)
                    Card.Changes -> ChangesCard(f, now)
                    Card.Forecast -> ForecastCard(f.forecast, planState, premium)
                    Card.Plane -> PlaneCard(f, now, planState, premium)
                    Card.Timeline -> TimelineCard(f, now)
                    Card.Yours -> YourDetailsCard(f, { seat, code, notes -> flights.setDetails(f.id, seat, code, notes); device.tap(Device.Tap.Success) }, { flights.setReason(f.id, it); device.tap() })
                    Card.Alerts -> Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                        AlertsCard(
                            f.alerts, on = state.settings.alertsOn && device.alertsAllowed.value,
                            onChange = { flights.setAlerts(f.id, it); device.tap() }, onFix = { nav.open(Screen.Alerts) },
                        )
                        if (!FlightClock.phase(f, now).isFinished) CountdownSwitch(f, state.settings, device.countdownAllowed.value) { flights.setCountdown(f.id, it); device.tap() }
                    }
                }
            }
            travelLater(f, now, state, flights, nav)
            if (shown.first() == Card.Trouble) keepsakes(f, state, flights, now, nav)
            if (live) item(key = "live") { LivePageRow(f, now, nav) }
            item(key = "source") {
                val check: (() -> Unit)? = if (f.source == FlightSource.Manual && !state.source.canLookUp) null else {
                    { checking = true; scope.launch { try { flights.refreshOne(f.id) } finally { checking = false } } }
                }
                var open by rememberSaveable(f.id) { mutableStateOf(false) }
                Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    SourceLine(f, now, checking, check.takeIf { !f.isSample })
                    if (f.lastUpdated != null) PillButton(tr(if (open) "Hide" else "Where this comes from"), { open = !open }, quiet = true)
                    if (open) SourcesCard(f, now)
                }
            }
            if (!f.isSample && !f.isFriend) item(key = "edit") { SoftButton(tr("Edit times and gates"), { nav.open(Screen.EditFlight(f.id)) }, Modifier.fillMaxWidth(), Icons.Rounded.Edit) }
            item(key = "delete") {
                SoftButton(tr("Delete flight"), {
                    JustRemoved.flight = f
                    device.tap(Device.Tap.Warning)
                    flights.remove(f.id)
                    onBack?.invoke()
                }, Modifier.fillMaxWidth(), Icons.Rounded.DeleteOutline, tint = Keepsky.colors.bad)
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
    }
}
