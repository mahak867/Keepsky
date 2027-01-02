package app.keepsky.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.keepsky.core.feed.FeedAvailability
import app.keepsky.core.feed.FeedModel
import app.keepsky.core.feed.FeedProblem
import app.keepsky.core.flight.FlightPick
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.plan.PlanModel
import app.keepsky.ui.detail.FlightDetailScreen
import app.keepsky.ui.feed.FeedHome
import app.keepsky.ui.feed.LocalNoticeDesk
import app.keepsky.ui.feed.NewPostScreen
import app.keepsky.ui.feed.NoticeDesk
import app.keepsky.ui.feed.PostScreen
import app.keepsky.ui.flights.AddFlightScreen
import app.keepsky.ui.flights.EditFlightScreen
import app.keepsky.ui.flights.TripScreen
import app.keepsky.ui.flights.FlightsHome
import app.keepsky.ui.friends.AgreeScreen
import app.keepsky.ui.friends.CompareScreen
import app.keepsky.ui.friends.ConnectScreen
import app.keepsky.ui.friends.FriendScreen
import app.keepsky.ui.friends.FriendsScreen
import app.keepsky.ui.globe.WithEarth
import app.keepsky.ui.keepsake.FlightOpeningOverlay
import app.keepsky.ui.keepsake.LocalFlightOpener
import app.keepsky.ui.keepsake.PassScreen
import app.keepsky.ui.keepsake.PrintScreen
import app.keepsky.ui.keepsake.PrintsScreen
import app.keepsky.ui.keepsake.StickerScreen
import app.keepsky.ui.keepsake.YearCardScreen
import app.keepsky.ui.keepsake.YearReviewScreen
import app.keepsky.ui.keepsake.rememberFlightOpener
import app.keepsky.ui.kit.BackGuards
import app.keepsky.ui.kit.LocalBackGuards
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.nav.Tab
import app.keepsky.ui.onboarding.OnboardingScreen
import app.keepsky.ui.passport.BadgeMoment
import app.keepsky.ui.passport.BadgesScreen
import app.keepsky.ui.passport.FlightSearchScreen
import app.keepsky.ui.passport.PassportHome
import app.keepsky.ui.passport.StatsScreen
import app.keepsky.ui.premium.PremiumScreen
import app.keepsky.ui.profile.ActivityScreen
import app.keepsky.ui.profile.EditProfileScreen
import app.keepsky.ui.profile.PeopleScreen
import app.keepsky.ui.profile.ProfileScreen
import app.keepsky.ui.settings.AboutScreen
import app.keepsky.ui.travel.AirportScreen
import app.keepsky.ui.travel.AirportsScreen
import app.keepsky.ui.settings.PrivacyScreen
import app.keepsky.ui.settings.AlertsScreen
import app.keepsky.ui.settings.BlockedScreen
import app.keepsky.ui.settings.DevicesScreen
import app.keepsky.ui.settings.FeedAccountScreen
import app.keepsky.ui.settings.FlightDataScreen
import app.keepsky.ui.settings.ServerScreen
import app.keepsky.ui.settings.SettingsScreen
import app.keepsky.ui.share.FollowScreen
import app.keepsky.ui.share.FriendFlightsScreen
import app.keepsky.ui.share.LivePageScreen
import app.keepsky.ui.share.PersonScreen
import app.keepsky.ui.share.SyncScreen
import app.keepsky.ui.sky.SkyHome
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Space
import app.keepsky.ui.travel.GuideScreen
import app.keepsky.ui.travel.ImportScreen
import app.keepsky.ui.travel.TripPlanningScreen
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import java.time.Instant

/** From here on there is room for the tabs at the side. */
private val RAIL_FROM = 600.dp

/** One stop of the navigator: a tab when [screen] is null. [key] keeps what was typed or scrolled there apart from the others. */
private data class Place(val tab: Tab, val depth: Int, val screen: Screen?) {
    val key: String get() = if (screen == null) "tab:${tab.name}" else "$depth:${screen.key}"
    /** Shows the night sky under the status bar. */
    val isGlobe: Boolean get() = if (screen == null) tab != Tab.Feed else screen is Screen.FlightDetail || screen is Screen.YearReview
}

private val Navigator.place: Place get() = Place(tab, screens.size, top)

/** One part of a store's state, so what shows it isn't drawn again when another part changes. */
@Composable
internal fun <S, T> StateFlow<S>.pick(read: (S) -> T): State<T> {
    val whole = collectAsState()
    return remember(this) { derivedStateOf { read(whole.value) } }
}

/** Nobody reads it: another value draws everything again, and with it every time on the screen. */
private val LocalClock24 = staticCompositionLocalOf<Boolean?> { null }

/**
 * The tabs, the screen on top of them, the way between them, and short messages at the bottom.
 *
 * [asked] is a screen a notification opens, and [onShown] says it was dealt with. [onTop] tells the activity what is
 * on top, for the status bar and for notifications that are no longer needed. [backHandler] is the phone's Back.
 */
@Composable
fun AppShell(
    flights: FlightsModel,
    feed: FeedModel,
    plan: PlanModel,
    version: String,
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit,
    asked: Screen? = null,
    onShown: () -> Unit = {},
    onTop: (screen: Screen?, isGlobe: Boolean) -> Unit = { _, _ -> },
    start: Tab = Tab.Flights,
) {
    val loaded by flights.state.pick { it.loaded }
    val onboarded by flights.state.pick { it.settings.onboarded }
    val satellite by flights.state.pick { it.settings.mapStyle != "standard" }
    val clock24 by flights.state.pick { it.settings.clock24 }
    Fmt.chosen24 = clock24
    // "Add a flight" on the last welcome page: the add screen opens once the tabs are there.
    var first by remember { mutableStateOf<Screen?>(null) }
    CompositionLocalProvider(LocalClock24 provides clock24) { WithEarth(satellite) { Box(Modifier.fillMaxSize().background(Keepsky.colors.ground)) {
        when {
            // The splash screen covers this moment.
            !loaded -> Unit
            !onboarded -> OnboardingScreen(flights = flights, onDone = {}, onAddFlight = { first = Screen.AddFlight })
            else -> Tabs(flights, feed, plan, version, backHandler, first ?: asked, { if (first != null) first = null else onShown() }, onTop, start)
        }
    } } }
    if (loaded && !onboarded) LaunchedEffect(Unit) { onTop(null, false) }
}

@Composable
private fun Tabs(
    flights: FlightsModel, feed: FeedModel, plan: PlanModel, version: String,
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit,
    asked: Screen?, onShown: () -> Unit, onTop: (Screen?, Boolean) -> Unit, start: Tab,
) {
    val nav = rememberSaveable(saver = Navigator.Saver) { Navigator(start) }
    val guards = remember { BackGuards() }
    val snackbars = remember { SnackbarHostState() }
    val place = nav.place
    val opener = rememberFlightOpener()

    // First, so that a dialog or a sheet inside a screen hears about Back before this does.
    backHandler(nav.canGoBack || opener.busy || guards.any) { if (!opener.cancel() && !guards.handle()) nav.back() }

    val tell by rememberUpdatedState(onTop)
    LaunchedEffect(place) { tell(place.screen, place.isGlobe) }
    LaunchedEffect(asked) {
        if (asked == null) return@LaunchedEffect
        nav.show(asked, flights)
        onShown()
    }
    val desk = remember { NoticeDesk() }
    Messages(feed, plan, nav, snackbars, desk)

    CompositionLocalProvider(LocalBackGuards provides guards, LocalNoticeDesk provides desk, LocalFlightOpener provides opener) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val underBars = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val wide = maxWidth >= RAIL_FROM
            var covered by remember { mutableStateOf(false) }
            // Turning the phone changes the bars, not the screen: it is moved, so the sky needn't load again.
            val places = remember { movableContentOf<Place, Dp> { at, inset -> Places(at, nav, flights, feed, plan, version, inset) } }
            // A screen reader stays on the badge while it is up.
            Box(Modifier.fillMaxSize().then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)) { if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Rail(nav, feed, feedAvailable(feed))
                    Box(Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))) {
                        places(place, underBars)
                        Snackbars(snackbars, underBars)
                        FlightOpeningOverlay(opener)
                    }
                }
            } else {
                val density = LocalDensity.current
                var barHeight by remember { mutableStateOf(92.dp + underBars) }
                places(place, barHeight)
                Dock(place.screen == null, nav, feed, feedAvailable(feed), Modifier.align(Alignment.BottomCenter).onSizeChanged { if (it.height > 0) barHeight = with(density) { it.height.toDp() } })
                Snackbars(snackbars, if (place.screen == null) barHeight else underBars)
                FlightOpeningOverlay(opener)
            } }
            BadgeMoment(flights) { covered = it }
        }
    }
}

/** Opens what a notification is about, in the tab it belongs to. A flight you removed since then only brings you to your flights. */
private fun Navigator.show(screen: Screen, flights: FlightsModel) {
    if (top == screen) return
    when (screen) {
        is Screen.FlightDetail -> {
            select(Tab.Flights)
            val now = flights.state.value
            // The icon's "Next flight" shortcut can't know which one that is.
            val id = if (screen.id == "next") FlightPick.featured(now.flights, Instant.now())?.id else screen.id
            if (id != null && now.find(id) != null) open(Screen.FlightDetail(id))
        }
        Screen.AddFlight, Screen.ImportFlights, is Screen.Follow -> {
            select(Tab.Flights)
            open(screen)
        }
        else -> {
            select(Tab.Feed)
            open(screen)
        }
    }
}

// Screens

@Composable
private fun Places(place: Place, nav: Navigator, flights: FlightsModel, feed: FeedModel, plan: PlanModel, version: String, bottomInset: Dp) {
    val reduce = LocalReduceMotion.current
    val opener = LocalFlightOpener.current
    val kept = rememberSaveableStateHolder()
    // Coming back finds a screen as it was left. Once it is closed for good, opening it again starts fresh.
    var open by remember { mutableStateOf(emptySet<String>()) }
    val now = nav.screens.mapIndexed { i, screen -> Place(nav.tab, i + 1, screen).key }.toSet()
    LaunchedEffect(now) {
        (open - now).forEach(kept::removeState)
        open = now
    }
    AnimatedContent(
        targetState = place,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            when {
                // The mark is over both, and the page takes over from it.
                opener?.busy == true -> EnterTransition.None togetherWith ExitTransition.None
                reduce -> fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                initialState.depth == targetState.depth && targetState.depth == 0 -> fadeIn(tween(210, delayMillis = 60)) togetherWith fadeOut(tween(90))
                else -> along(if (nav.forward) 1 else -1)
            }
        },
        contentKey = { it.key },
        label = "screen",
    ) { shown ->
        kept.SaveableStateProvider(shown.key) {
            // An opaque ground of its own, so nothing shows through while one screen leaves and the next arrives.
            Box(Modifier.fillMaxSize().background(Keepsky.colors.sheet)) { Content(shown, nav, flights, feed, plan, version, bottomInset) }
        }
    }
}

/** A short move to the side with a fade: the next screen lies after this one, and Back goes the other way. */
private fun along(direction: Int): ContentTransform =
    (slideInHorizontally(tween(300)) { direction * it / 12 } + fadeIn(tween(210, delayMillis = 60))) togetherWith
        (slideOutHorizontally(tween(300)) { -direction * it / 12 } + fadeOut(tween(90)))

@Composable
private fun Content(place: Place, nav: Navigator, flights: FlightsModel, feed: FeedModel, plan: PlanModel, version: String, bottomInset: Dp) {
    when (val screen = place.screen) {
        null -> when (place.tab) {
            Tab.Flights -> FlightsHome(flights = flights, plan = plan, nav = nav, bottomInset = bottomInset, feedAvailable = feedAvailable(feed))
            Tab.Feed -> FeedHome(feed = feed, flights = flights, nav = nav, bottomInset = bottomInset)
            Tab.Sky -> SkyHome(flights = flights, bottomInset = bottomInset)
            Tab.Passport -> PassportHome(flights = flights, plan = plan, nav = nav, bottomInset = bottomInset)
        }
        is Screen.FlightDetail -> FlightDetailScreen(id = screen.id, flights = flights, plan = plan, feedAvailable = feedAvailable(feed), nav = nav)
        is Screen.EditFlight -> EditFlightScreen(id = screen.id, flights = flights, nav = nav)
        is Screen.Trip -> TripScreen(screen.flightId, flights, nav)
        Screen.AddFlight -> AddFlightScreen(flights = flights, nav = nav)
        Screen.ImportFlights -> ImportScreen(flights = flights, nav = nav)
        is Screen.Post -> PostScreen(id = screen.id, feed = feed, nav = nav)
        is Screen.NewPost -> NewPostScreen(flightId = screen.flightId, feed = feed, flights = flights, nav = nav)
        is Screen.Profile -> ProfileScreen(id = screen.id, feed = feed, plan = plan, nav = nav)
        is Screen.People -> PeopleScreen(id = screen.id, followers = screen.followers, feed = feed, nav = nav)
        Screen.EditProfile -> EditProfileScreen(feed = feed, flights = flights, nav = nav)
        Screen.Activity -> ActivityScreen(feed = feed, nav = nav)
        Screen.Settings -> SettingsScreen(flights = flights, plan = plan, nav = nav, version = version, feedAvailable = feedAvailable(feed))
        Screen.FlightData -> FlightDataScreen(flights = flights, nav = nav)
        Screen.Alerts -> AlertsScreen(flights = flights, plan = plan, nav = nav, feedAvailable = feedAvailable(feed))
        Screen.TripPlanning -> TripPlanningScreen(flights = flights, nav = nav)
        Screen.FeedAccount -> FeedAccountScreen(feed = feed, plan = plan, nav = nav)
        Screen.Devices -> DevicesScreen(feed = feed, nav = nav)
        Screen.Blocked -> BlockedScreen(feed = feed, nav = nav)
        Screen.Server -> ServerScreen(flights = flights, feed = feed, nav = nav)
        is Screen.Guide -> GuideScreen(screen.id, flights, nav)
        Screen.Airports -> AirportsScreen(flights, nav)
        is Screen.AirportPage -> AirportScreen(screen.code, flights, nav)
        Screen.About -> AboutScreen(version = version, nav = nav)
        Screen.Privacy -> PrivacyScreen(nav)
        Screen.Premium -> PremiumScreen(plan = plan, nav = nav)
        is Screen.Badges -> BadgesScreen(family = screen.family, flights = flights, nav = nav)
        Screen.FlightSearch -> FlightSearchScreen(flights = flights, nav = nav)
        Screen.Stats -> StatsScreen(flights = flights, plan = plan, nav = nav)
        is Screen.Pass -> PassScreen(id = screen.id, flights = flights, nav = nav)
        is Screen.PrintOf -> PrintScreen(id = screen.id, flights = flights, nav = nav)
        Screen.Prints -> PrintsScreen(flights = flights, nav = nav)
        is Screen.YearReview -> YearReviewScreen(year = screen.year, flights = flights, nav = nav)
        is Screen.YearCard -> YearCardScreen(year = screen.year, flights = flights, nav = nav)
        is Screen.Sticker -> StickerScreen(screen.year, flights, nav)
        is Screen.Live -> LivePageScreen(id = screen.id, flights = flights, nav = nav)
        is Screen.Follow -> FollowScreen(link = screen.link, flights = flights, nav = nav)
        Screen.FriendFlights -> FriendFlightsScreen(flights = flights, nav = nav)
        is Screen.Person -> PersonScreen(name = screen.name, flights = flights, nav = nav)
        Screen.Sync -> SyncScreen(nav = nav)
        Screen.Friends -> FriendsScreen(feed = feed, plan = plan, nav = nav)
        Screen.Connect -> ConnectScreen(feed = feed, plan = plan, nav = nav)
        is Screen.Friend -> FriendScreen(id = screen.id, feed = feed, plan = plan, nav = nav)
        is Screen.Agree -> AgreeScreen(id = screen.id, feed = feed, plan = plan, nav = nav)
        is Screen.Compare -> CompareScreen(id = screen.id, feed = feed, flights = flights, plan = plan, nav = nav)
    }
}

@Composable
internal fun feedAvailable(feed: FeedModel): Boolean {
    val availability by feed.state.pick { it.availability }
    return availability == FeedAvailability.Ready || availability == FeedAvailability.Sample
}

// Short messages

/** Says what didn't go through, or what became of a purchase. A newer message takes the place of an older one. */
@Composable
private fun Messages(feed: FeedModel, plan: PlanModel, nav: Navigator, snackbars: SnackbarHostState, desk: NoticeDesk) {
    LaunchedEffect(feed, snackbars) {
        // A feed screen says it itself, and can ask for a name on the spot.
        feed.notices.filter { desk.frames == 0 }.collectLatest { problem ->
            val needsAccount = problem.kind == FeedProblem.Kind.SignedOut
            val answer = snackbars.showSnackbar(problem.message, if (needsAccount) tr("Set up") else null, duration = SnackbarDuration.Short)
            if (answer == SnackbarResult.ActionPerformed) nav.open(Screen.Profile("me"))
        }
    }
    LaunchedEffect(plan, snackbars) {
        // The Premium screen shows its own messages in place.
        combine(plan.state, snapshotFlow { nav.top == Screen.Premium }) { s, there -> s.message.takeIf { !there } }.distinctUntilChanged().filterNotNull().collect { message ->
            snackbars.showSnackbar(message, duration = SnackbarDuration.Long)
            // Only now, so a message that came up while the app was closed isn't lost.
            plan.clearMessage()
        }
    }
}

@Composable
private fun Snackbars(state: SnackbarHostState, bottomInset: Dp) {
    val c = Keepsky.colors
    Box(Modifier.fillMaxSize().imePadding().padding(bottom = bottomInset), contentAlignment = Alignment.BottomCenter) {
        SnackbarHost(state, Modifier.widthIn(max = Space.reading)) { data ->
            Snackbar(data, shape = Corner.inner, containerColor = c.raised, contentColor = c.ink, actionColor = c.sky, dismissActionContentColor = c.muted)
        }
    }
}
