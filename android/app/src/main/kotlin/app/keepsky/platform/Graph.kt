package app.keepsky.platform

import android.content.Context
import android.text.format.DateFormat
import app.keepsky.BuildConfig
import app.keepsky.core.data.AdsbFiSource
import app.keepsky.core.data.AeroDataBoxSource
import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.feed.FeedAvailability
import app.keepsky.core.feed.FeedKey
import app.keepsky.core.feed.FeedRules
import app.keepsky.core.feed.FeedServer
import app.keepsky.core.feed.FeedSource
import app.keepsky.core.feed.FeedStore
import app.keepsky.core.feed.HttpFeedApi
import app.keepsky.core.feed.PendingPost
import app.keepsky.core.flight.AlertPolicy
import app.keepsky.core.flight.Countdown
import app.keepsky.core.flight.FlightStore
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.flight.Fmt
import app.keepsky.core.flight.Settings
import app.keepsky.core.flight.WidgetFaces
import app.keepsky.core.friends.FriendsStore
import app.keepsky.core.plan.HttpPlanApi
import app.keepsky.core.plan.PlanStore
import app.keepsky.core.plan.PremiumFeature
import app.keepsky.core.server.DeviceSync
import app.keepsky.core.server.HttpKeepskyServer
import app.keepsky.core.server.LivePagesStore
import app.keepsky.core.store.Clock
import app.keepsky.core.travel.AirportMap
import app.keepsky.core.travel.OpenAirportMap
import app.keepsky.core.weather.Skies
import app.keepsky.core.weather.WebSkies
import app.keepsky.core.travel.WakePlan
import app.keepsky.ui.share.Sharing
import coil.ImageLoader
import app.keepsky.ui.update.UpdateCenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Everything the app is made of, built once per process and wired by hand. A notification or a background check can
 * start the process without a screen, so the feed connects only when someone asks for it ([useFeed]).
 */
class Graph(private val app: Context, val alerts: Alerts) {
    /** The feed and the plan are read and changed on the main thread only. */
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** True while the app is on screen, where a badge says what a notification would. */
    @Volatile var visible = false

    private val files = DiskFiles(app)
    private val secrets = KeystoreSecrets(app)
    private val connectivity = PhoneConnectivity(app)
    private val reminders = Reminders(app)
    private val wakes = Wakes(app)
    private val outside = Glance(app)
    private val notes = app.getSharedPreferences("keepsky.notes", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).build()

    val billing = PlayBilling(app)

    val plan = PlanStore(
        main, secrets, billing, listOf(BuildConfig.PRODUCT_MONTHLY, BuildConfig.PRODUCT_YEARLY).filter { it.isNotBlank() }, Clock.system, Dispatchers.IO,
    ) { url -> HttpPlanApi(url, FeedKey(secrets, url)::token, http) }

    /** Open-Meteo is free only while the app sells nothing, so a build with a plan to sell goes without its hours. */
    val skies: Skies = WebSkies(http, landingHours = BuildConfig.PRODUCT_MONTHLY.isBlank() && BuildConfig.PRODUCT_YEARLY.isBlank())

    val airportMap: AirportMap = OpenAirportMap(http, files)

    val flights = FlightStore(
        scope = background, files = files, secrets = secrets, clock = Clock.system, connectivity = connectivity, airports = AirportDatabase.shared,
        server = ::server, source = { url -> AeroDataBoxSource(url, FeedKey(secrets, url, use = "lookup")::token, client = http) },
        // adsb.fi is for personal, non-commercial use, which a released app isn't.
        positionSource = if (BuildConfig.DEBUG) AdsbFiSource(http) else null, skies = skies,
        isEarlyWarningsUnlocked = { plan.state.value.unlocked(PremiumFeature.EarlyWarnings) },
        onAlerts = { alerts.show(it) },
    )

    val feed = FeedStore(main, files, secrets, Clock.system, connectivity, Dispatchers.IO) { url, key -> HttpFeedApi(url, key::token, http) }

    /** Friends are on the feed's server, under the feed's account, so this asks for nothing until the feed is connected. */
    val friends = FriendsStore(main, feed, files, Clock.system, Dispatchers.IO) { loaded().flights }

    private val livePages = LivePagesStore(background, secrets, Clock.system, { flights.state.value.settings.useMiles }) { url -> HttpKeepskyServer(url, http) }
    private val devices = DeviceSync(background, flights, files, secrets, Clock.system) { url -> HttpKeepskyServer(url, http) }
    val sharing = Sharing(livePages, devices)

    /** Kept for as long as the app runs, so a turned screen doesn't load it again. */
    val earth by lazy { PhoneEarth(app) }
    /** Null in the builds that Google Play keeps up to date. */
    val updates: UpdateCenter? = updates(app, main, http) { visible }
    val photoLoader: ImageLoader by lazy { FeedPhotos.loader(app, http) }

    init {
        readClock()
        main.launch {
            whenLoaded().map { server(it.settings) }.distinctUntilChanged().collect { plan.connect(it) }
        }
        background.launch {
            whenLoaded().map { server(it.settings) }.distinctUntilChanged().collect { url ->
                livePages.connect(url)
                devices.connect(url)
                devices.syncIfDue()
            }
        }
        // Whatever changed a flight, its live page hears of it, and so do your other devices.
        background.launch {
            whenLoaded().map { it.flights + it.friendFlights }.distinctUntilChanged().conflate().collect { livePages.syncAll(it) }
        }
        background.launch {
            devices.follow(whenLoaded().map { Triple(it.flights, it.friendFlights, it.settings) }.distinctUntilChanged())
        }
        background.launch {
            whenLoaded().map { it.settings.clock24 }.distinctUntilChanged().drop(1).collect { setReminders(); glance() }
        }
        background.launch {
            whenLoaded().map { remindersFor(it) }.distinctUntilChanged().collect { reminders.set(it) }
        }
        background.launch {
            whenLoaded().filter { it.settings.wakes.isNotEmpty() || wakes.any }.map { it.flights to it.settings }.distinctUntilChanged().collect { setWakes() }
        }
        background.launch {
            whenLoaded().map { listOf(WidgetFaces.digest(it.flights), it.settings.countdown, it.settings.appearance, it.settings.citizenship, it.source.canLookUp) }.distinctUntilChanged().collect { glance() }
        }
        background.launch {
            combine(whenLoaded(), livePages.state) { it, _ -> pace(it) to it.settings.feedAlerts }.distinctUntilChanged().collect { schedule() }
        }
        main.launch { followConnection() }
    }

    private fun whenLoaded() = flights.state.filter { it.loaded }

    private suspend fun loaded(): FlightsState = flights.state.first { it.loaded }

    private fun server(settings: Settings): String? = FeedServer.clean(settings.serverUrl.ifBlank { BuildConfig.SERVER_URL })

    private fun source(settings: Settings): FeedSource {
        val url = server(settings)
        return when {
            url != null -> FeedSource.Server(url)
            settings.sampleTrips -> FeedSource.Sample
            else -> FeedSource.None
        }
    }

    // The feed

    /** Connects the feed, now and whenever the server or sample mode changes. Asking again does nothing. */
    suspend fun useFeed() = connectingFeed.await()

    private val connectingFeed by lazy {
        main.async {
            feed.connect(source(loaded().settings))
            main.launch { whenLoaded().map { source(it.settings) }.distinctUntilChanged().collect { feed.connect(it) } }
            main.launch {
                whenLoaded().map { FeedRules.routes(it.flights, sampleFeed = source(it.settings) == FeedSource.Sample) }
                    .distinctUntilChanged().flowOn(Dispatchers.Default).collect { feed.setMyRoutes(it) }
            }
            main.launch { followAccount() }
            main.launch { followPending() }
            main.launch { feed.state.map { it.unread.unread }.distinctUntilChanged().collect { if (visible) alerts.knowsActivity(it) } }
            Unit
        }
    }

    /** Another account can bring another plan, for one when this device is linked to it. */
    private suspend fun followAccount() {
        feed.state.filter { it.availability == FeedAvailability.Ready }.map { it.account?.id }.distinctUntilChanged().collect { id ->
            if (id == notes.getString(ACCOUNT, null)) return@collect
            notes.edit().putString(ACCOUNT, id).apply()
            plan.refresh(force = true)
            withContext(Dispatchers.Default) { schedule() }
        }
    }

    /** A post still goes out when the app is closed before it could be sent. */
    private suspend fun followPending() {
        var waiting = false
        feed.state.map { s -> s.availability != FeedAvailability.Sample && s.pending.any { it.state != PendingPost.State.Failed } }.distinctUntilChanged().collect { now ->
            if (now) OutboxWorker.start(app) else if (waiting) OutboxWorker.stop(app)
            waiting = now
        }
    }

    /** True when this device has an account on the server in use. */
    suspend fun hasFeedAccount(): Boolean {
        val url = server(loaded().settings) ?: return false
        // The account is on screen a moment before it is on disk.
        return feed.state.value.let { it.availability == FeedAvailability.Ready && it.account != null } || withContext(Dispatchers.IO) { feed.hasSavedAccount(url) }
    }

    /** Sends waiting posts. False when some still wait. */
    suspend fun flushOutbox(): Boolean {
        useFeed()
        return feed.flushOutbox()
    }

    /** Asks the server for news about your posts, a few times a day at most, and says so when there is some. */
    suspend fun checkActivity() {
        val last = notes.getLong(ACTIVITY_AT, 0)
        val now = System.currentTimeMillis()
        if (visible || now - last in 0 until ACTIVITY_GAP.toMillis() || !loaded().settings.feedAlerts || !hasFeedAccount()) return
        // Noted before asking, so a server that doesn't answer isn't asked again at every check.
        notes.edit().putLong(ACTIVITY_AT, now).apply()
        useFeed()
        withTimeoutOrNull(20_000) { feed.state.first { it.account != null } } ?: return
        feed.refreshUnread()
        if (!visible) alerts.showActivity(feed.state.value.unread)
    }

    // Flights

    private fun remindersFor(state: FlightsState) = state.flights.flatMap { AlertPolicy.reminders(it, state.settings, Instant.now()) }

    /** Sets every reminder again, whether or not something changed. */
    suspend fun setReminders() {
        readClock()
        reminders.set(remindersFor(loaded()))
    }

    /** Moves each wake-up alarm with its flight, and says so when one moved. */
    suspend fun setWakes() {
        val state = loaded()
        val settled = WakePlan.settle(state.flights, state.settings, Instant.now())
        if (settled.wakes != state.settings.wakes) flights.updateSettings { it.copy(wakes = settled.wakes) }
        wakes.set(settled.wakes, state.flights, state.settings)
        // With the app open you moved it yourself, or you see it move.
        if (!visible) settled.moved.forEach { wakes.tellMoved(it) }
    }

    /** Draws the countdown on the lock screen and the widgets again, and sets when to do that next. */
    suspend fun glance() {
        val state = loaded()
        readClock()
        outside.show(state)
    }

    /** Swiped away: this flight's countdown stays away. */
    suspend fun hideCountdown(id: String) {
        val state = loaded()
        val flight = state.flights.firstOrNull { it.id == id } ?: return
        flights.setCountdown(id, Countdown.choice(flight, state.settings, on = false))
        // The process may be gone a moment from now.
        flights.saved()
    }

    /** Asks for news about one flight, for a button outside the app. What changed is told as always. */
    suspend fun checkFlight(id: String) {
        loaded()
        flights.refreshOne(id)
        flights.saved()
    }

    /** Checks the flights that are due and says what changed. */
    suspend fun checkFlights() {
        val state = loaded()
        // Whether early warnings are included has to be known before one could be sent.
        if (server(state.settings) != null) withTimeoutOrNull(5_000) { plan.state.first { it.answer != null } }
        alerts.show(flights.refreshInBackground())
        val url = server(state.settings)
        // The process may be gone right after this, so what follows by itself while the app runs is waited for here.
        withTimeoutOrNull(40_000) {
            livePages.connect(url)
            devices.connect(url)
            devices.syncIfDue()
            val now = loaded()
            livePages.syncAll(now.flights + now.friendFlights)
        }
    }

    private fun pace(state: FlightsState) = RefreshWorker.pace(state, Instant.now(), outside.hasWidgets, livePages.state.value.pages.mapTo(HashSet()) { it.flightId }, outside.followed)

    /** Sets how often the background check runs: as often as the next flight or the feed needs, or not at all. */
    suspend fun schedule() {
        val state = loaded()
        val feedPace = RefreshWorker.SELDOM.takeIf { state.settings.feedAlerts && hasFeedAccount() }
        RefreshWorker.schedule(app, pace(state) ?: feedPace)
    }

    // Coming and going

    /** The app is on screen again. */
    fun resumed() {
        readClock()
        flights.refreshIfDue()
        plan.refresh()
        background.launch { devices.syncIfDue() }
        // Notifications may have been allowed since, or the clock set to 24 hours.
        background.launch { glance() }
        main.launch {
            useFeed()
            feed.connectivityChanged()
            feed.refreshUnread()
            friends.becameActive()
        }
    }

    /** 12 or 24 hours. Unlike the language, this changes without the app being told. */
    private fun readClock() {
        Fmt.clock24 = DateFormat.is24HourFormat(app)
        flights.state.value.let { if (it.loaded) Fmt.chosen24 = it.settings.clock24 }
    }

    private suspend fun followConnection() {
        var online = connectivity.isOnline()
        connectivity.changes.collect {
            // Moving from Wi-Fi to mobile data looks like a short break.
            delay(500)
            val now = connectivity.isOnline()
            if (now == online) return@collect
            online = now
            feed.connectivityChanged()
            flights.refreshIfDue()
            if (now) plan.refresh()
        }
    }

    private companion object {
        const val ACCOUNT = "plan_account"
        const val ACTIVITY_AT = "activity_checked_at"
        val ACTIVITY_GAP: Duration = Duration.ofHours(3)
    }
}
