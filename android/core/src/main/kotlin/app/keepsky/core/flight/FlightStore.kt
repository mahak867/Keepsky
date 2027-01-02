package app.keepsky.core.flight

import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.data.FlightDataException
import app.keepsky.core.data.FlightDataSource
import app.keepsky.core.data.PositionSource
import app.keepsky.core.data.Problems
import app.keepsky.core.data.SampleFlightSource
import app.keepsky.core.flight.FlightReconciler.withEvents
import app.keepsky.core.friends.knowing
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.model.AlertLevel
import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.TravelReason
import app.keepsky.core.model.ValueStamp
import app.keepsky.core.model.FlightEvent
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import app.keepsky.core.store.Clock
import app.keepsky.core.store.Connectivity
import app.keepsky.core.store.FileStore
import app.keepsky.core.store.SecretStore
import app.keepsky.core.weather.Skies
import app.keepsky.core.weather.isAmerican
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Your flights, kept on the device and kept current.
 *
 * It checks by itself when it opens, when [refreshIfDue] is called (coming back to the app, or back online) and in
 * [refreshInBackground], and spends at most one lookup per flight in ten minutes on that. [refresh] and [refreshOne]
 * are the reader asking, so they look right away.
 */
class FlightStore(
    private val scope: CoroutineScope,
    private val files: FileStore,
    private val secrets: SecretStore,
    private val clock: Clock,
    private val connectivity: Connectivity,
    private val airports: Lazy<AirportDatabase>,
    /** The address of Keepsky's server, which looks flights up; null when there is none. */
    private val server: (Settings) -> String?,
    private val source: (server: String) -> FlightDataSource,
    private val positionSource: PositionSource? = null,
    private val skies: Skies? = null,
    private val isEarlyWarningsUnlocked: () -> Boolean = { true },
    /** Shows alerts that come up while the app is open. */
    private val onAlerts: (List<Alert>) -> Unit = {},
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : FlightsModel {
    private val samples = SampleFlightSource(airports, clock)

    /** Everything that outlives the app. Only ever replaced whole, inside [edit]. */
    private data class Saved(
        val flights: List<Flight> = emptyList(),
        val settings: Settings = Settings(),
        /** Sample trips you removed, by id. */
        val hiddenSamples: Set<String> = emptySet(),
        /** When each flight was last looked up, found or not. */
        val checkedAt: Map<String, Long> = emptyMap(),
        val lastSent: Map<String, String> = emptyMap(),
    )

    @Serializable
    private data class FlightsFile(
        val version: Int = 1,
        val flights: List<JsonElement> = emptyList(),
        val hiddenSamples: Set<String> = emptySet(),
        val checkedAt: Map<String, Long> = emptyMap(),
    )

    /** What the server last said about looking flights up, so that a start without a connection knows too. */
    @Serializable
    private data class LookupsFile(val server: String, val on: Boolean, val askedAt: Long)

    private class Lookups(val server: String, val source: FlightDataSource, val on: Boolean, val askedAt: Instant)

    private val lock = Any()
    private var saved = Saved()
    /** Changes made before the files were read, to make again on top of them. */
    private val early = mutableListOf<(Saved) -> Saved>()
    private val loaded = CompletableDeferred<Unit>()
    private var lookups: Lookups? = null
    private val dataSource: FlightDataSource? get() = lookups?.takeIf { it.on }?.source
    private var sampleTrips: List<Flight> = emptyList()
    private var samplesMadeAt: Instant = Instant.EPOCH

    private val writing = Mutex()
    private var written = Saved()
    private val refreshing = Mutex()
    private val inboundCheckedAt = mutableMapOf<String, Instant>()
    private val failedAt = mutableMapOf<String, Instant>()
    /** After the limit or a refused key, nothing is asked for automatically until then: every answer would be the same. */
    @Volatile private var pausedUntil: Instant = Instant.EPOCH
    /** Added since the last check: fresh from a lookup, but with no word yet on where the plane is. */
    private val justAdded: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val _state = MutableStateFlow(FlightsState(online = connectivity.isOnline()))
    override val state: StateFlow<FlightsState> = _state.asStateFlow()

    init {
        scope.launch(io) {
            load()
            refreshIfDue()
        }
    }

    // Saved data

    private fun load() {
        airports.value
        val flightsFile = readFile(FLIGHTS, FlightsFile.serializer()) ?: FlightsFile()
        val flights = flightsFile.flights.mapNotNull { item -> runCatching { KeepskyJson.decodeFromJsonElement(Flight.serializer(), item) }.getOrNull() }
        // One flight that can't be read doesn't take the others with it, but the file it was in is kept.
        if (flights.size < flightsFile.flights.size) files.read(FLIGHTS)?.let { files.write("$FLIGHTS.bad", it) }
        val fromDisk = Saved(
            flights = flights,
            settings = readFile(SETTINGS, Settings.serializer()) ?: Settings(),
            hiddenSamples = flightsFile.hiddenSamples,
            checkedAt = flightsFile.checkedAt,
            lastSent = readFile(ALERTS, alertsSerializer) ?: emptyMap(),
        )
        if (secrets.has(OLD_KEY)) secrets.write(OLD_KEY, null)
        synchronized(lock) {
            saved = early.fold(fromDisk) { data, change -> change(data) }
            lookups = open(server(saved.settings))
            early.clear()
            written = fromDisk
            loaded.complete(Unit)
        }
        publish()
        save()
    }

    /** Null when there is no file, or when it can't be read: then it is set aside as "name.bad", never lost. */
    private fun <T> readFile(name: String, serializer: KSerializer<T>): T? {
        val text = runCatching { files.read(name) }.getOrNull() ?: return null
        return runCatching { KeepskyJson.decodeFromString(serializer, text) }.getOrElse {
            files.write("$name.bad", text)
            null
        }
    }

    private fun edit(block: (Saved) -> Saved) {
        synchronized(lock) {
            if (!loaded.isCompleted) early += block
            val next = block(saved)
            if (loaded.isCompleted && next.settings.serverUrl != saved.settings.serverUrl) {
                lookups = open(server(next.settings))
                refreshIfDue()
            }
            val ids = next.flights.mapTo(mutableSetOf()) { it.id }
            saved = next.copy(checkedAt = next.checkedAt.filterKeys { it in ids }, lastSent = next.lastSent.filterKeys { it.substringBefore('|') in ids })
        }
        publish()
        save()
    }

    private fun save() {
        scope.launch(io) { writeChanges() }
    }

    /** Returns once everything is on disk, or the device refused it. */
    suspend fun saved() = withContext(io) { writeChanges() }

    /** Writes the files that changed. When the device refuses (a full disk), the next change tries again. */
    private suspend fun writeChanges() {
        loaded.await()
        writing.withLock {
            val now = synchronized(lock) { saved }
            runCatching {
                if (now.flights != written.flights || now.hiddenSamples != written.hiddenSamples || now.checkedAt != written.checkedAt) {
                    // A made-up flight is for this session; it never joins yours on disk.
                    val flights = now.flights.filterNot { it.isSample }.map { KeepskyJson.encodeToJsonElement(Flight.serializer(), it) }
                    val file = FlightsFile(flights = flights, hiddenSamples = now.hiddenSamples, checkedAt = now.checkedAt)
                    files.write(FLIGHTS, KeepskyJson.encodeToString(FlightsFile.serializer(), file))
                }
                if (now.settings != written.settings) files.write(SETTINGS, KeepskyJson.encodeToString(Settings.serializer(), now.settings))
                if (now.lastSent != written.lastSent) files.write(ALERTS, KeepskyJson.encodeToString(alertsSerializer, now.lastSent))
            }.onSuccess { written = now }
        }
    }

    // What the screens see

    private fun publish(also: (FlightsState) -> FlightsState = { it }) {
        synchronized(lock) {
            val (friends, own) = saved.flights.partition { it.isFriend }
            val shown = (own + currentSamples()).sortedBy { it.departure.scheduled }
            val followed = friends.sortedBy { it.departure.scheduled }
            val newest = own.filter { it.source == FlightSource.Live }.mapNotNull { it.lastUpdated }.maxOrNull()
            _state.update { also(it.copy(loaded = loaded.isCompleted, flights = shown, friendFlights = followed, settings = saved.settings, source = sourceStatus(), lastRefresh = newest)) }
        }
    }

    private fun sourceStatus(): SourceStatus {
        val live = dataSource
        return when {
            live != null -> SourceStatus(live.name, live.isSample, canLookUp = true)
            saved.settings.sampleTrips -> SourceStatus(samples.name, isSample = true, canLookUp = false)
            else -> SourceStatus(tr("You"), isSample = false, canLookUp = false)
        }
    }

    /** The sample trips as the clock has them now. They are made again around the clock once they have run on for a few hours. */
    private fun currentSamples(): List<Flight> {
        if (!loaded.isCompleted || !saved.settings.sampleTrips) {
            sampleTrips = emptyList()
            return emptyList()
        }
        val now = clock.now()
        if (sampleTrips.isEmpty() || Duration.between(samplesMadeAt, now).abs() > SAMPLES_LAST) {
            val before = sampleTrips.associateBy { it.id }
            sampleTrips = samples.sampleTrips(now).map { trip -> before[trip.id]?.let { trip.withYours(it) } ?: trip }
            samplesMadeAt = now
        }
        sampleTrips = sampleTrips.map { samples.settle(it, now) }
        return sampleTrips.filter { it.id !in saved.hiddenSamples }
    }

    private fun Flight.withYours(from: Flight) = copy(seat = from.seat, cabin = from.cabin, bookingCode = from.bookingCode, notes = from.notes, alerts = from.alerts, countdown = from.countdown)

    // Your flights

    override fun add(flight: Flight): String {
        val now = clock.now()
        var kept = flight.id
        edit { data ->
            val twin = data.flights.firstOrNull { isSameFlight(it, flight) }
            kept = twin?.id ?: flight.id
            if (twin != null) {
                data.copy(flights = data.flights.map { if (it.id == twin.id) FlightReconciler.merge(twin, flight, now) else it })
            } else {
                val how = flight.friendName?.let { tr("Shared by %@", it) } ?: tr("Added to your flights")
                val added = if (flight.events.isEmpty()) flight.withEvents(listOf(FlightEvent(now, EventKind.Added, how))) else flight
                // One just looked up doesn't need looking up again.
                val checked = if (flight.source == FlightSource.Live) data.checkedAt + (flight.id to now.toEpochMilli()) else data.checkedAt
                data.copy(flights = data.flights.filterNot { it.id == flight.id } + added, checkedAt = checked, settings = data.settings.knowing(flight.friendName))
            }
        }
        justAdded += kept
        refreshIfDue()
        return kept
    }

    override fun addAll(flights: List<Flight>): Int {
        val now = clock.now()
        var added = emptyList<Flight>()
        edit { data ->
            // A logbook holds thousands, so each flight is looked for by what names it and not against every other.
            val known = data.flights.flatMapTo(mutableSetOf(), ::sameFlightKeys)
            added = flights.filter { f -> sameFlightKeys(f).let { keys -> keys.none(known::contains).also { if (it) known += keys } } }
                .map { it.withEvents(listOf(FlightEvent(now, EventKind.Added, tr("Added to your flights")))) }
            val checked = added.filter { it.source == FlightSource.Live }.associate { it.id to now.toEpochMilli() }
            data.copy(flights = data.flights + added, checkedAt = data.checkedAt + checked)
        }
        justAdded += added.map { it.id }
        refreshIfDue()
        return added.size
    }

    override fun addManual(input: ManualFlight): FlightProblem? {
        val departs = input.departure.atZone(input.from.zone).toInstant()
        val arrives = input.arrival.atZone(input.to.zone).toInstant()
        val number = FlightNumber.parse(input.number)
        val problem = when {
            number == null -> Problems.badNumber()
            input.from.code == input.to.code -> refuse(tr("Choose two different airports"))
            else -> wrongTimes(departs, arrives)
        }
        if (number == null || problem != null) return problem
        val flight = Flight(
            number = FlightNumber.display(input.number),
            airlineName = input.airline.trim(),
            airlineIata = number.airline,
            departure = Endpoint(input.from, departs),
            arrival = Endpoint(input.to, arrives),
            source = FlightSource.Manual,
            sourceName = tr("You"),
            lastUpdated = clock.now(),
        )
        if (synchronized(lock) { saved.flights.any { isSameFlight(it, flight) } }) return refuse(tr("Already in your flights"))
        add(flight)
        return null
    }

    private fun refuse(why: String) = FlightProblem(FlightProblem.Kind.NotFound, why)

    private fun wrongTimes(departs: Instant, arrives: Instant): FlightProblem? = when {
        arrives <= departs -> refuse(tr("Arrival must be after departure"))
        Duration.between(departs, arrives) > LONGEST_FLIGHT -> refuse(tr("That is more than 24 hours in the air. Check the dates and times."))
        else -> null
    }

    override fun edit(id: String, edit: FlightEdit): FlightProblem? {
        val before = state.value.find(id) ?: return Problems.notFound()
        val departs = edit.departure?.atZone(before.departure.airport.zone)?.toInstant() ?: before.departure.scheduled
        val arrives = edit.arrival?.atZone(before.arrival.airport.zone)?.toInstant() ?: before.arrival.scheduled
        wrongTimes(departs, arrives)?.let { return it }
        fun clean(text: String?) = text?.trim()?.ifEmpty { null }
        // A new time takes the place of whatever was worked out from the old one.
        fun Endpoint.at(time: Instant) = if (time == scheduled) this else copy(scheduled = time, revised = null, actual = null, runway = null)
        editFlight(id) { f ->
            f.copy(
                departure = f.departure.at(departs).copy(terminal = clean(edit.departureTerminal), gate = clean(edit.departureGate)),
                arrival = f.arrival.at(arrives).copy(terminal = clean(edit.arrivalTerminal), baggageBelt = clean(edit.baggageBelt)),
                phase = when { edit.cancelled == true -> FlightPhase.Cancelled; edit.cancelled == false && f.phase == FlightPhase.Cancelled -> FlightPhase.Scheduled; else -> f.phase },
                phaseIsReported = edit.cancelled ?: f.phaseIsReported, cabin = clean(edit.cabin),
            ).let { it.copy(stamps = ValueStamp.after(f, it, it.copy(source = FlightSource.Manual, sourceName = tr("You")), clock.now())) }
        }
        return null
    }

    /** What was set for the flight removed last, in case it comes back: its alarm is taken off as soon as it is gone. */
    @Volatile private var lastWake: Pair<String, Long>? = null

    override fun remove(id: String) = edit { data ->
        data.settings.wakes[id]?.let { lastWake = id to it }
        if (isSampleTrip(id)) data.copy(hiddenSamples = data.hiddenSamples + id) else data.copy(flights = data.flights.filterNot { it.id == id })
    }

    override fun removeFriend(name: String) = edit { data ->
        data.copy(flights = data.flights.filterNot { it.friendName == name }, settings = data.settings.copy(friends = data.settings.friends.filterNot { it.name == name }))
    }

    override fun restore(flight: Flight) = edit { data ->
        if (flight.id in data.hiddenSamples) data.copy(hiddenSamples = data.hiddenSamples - flight.id)
        else data.copy(
            flights = data.flights.filterNot { it.id == flight.id } + flight,
            settings = lastWake?.takeIf { it.first == flight.id && it.second > clock.now().toEpochMilli() }?.let { data.settings.copy(wakes = data.settings.wakes + it) } ?: data.settings,
        )
    }

    override fun setDetails(id: String, seat: String?, bookingCode: String?, notes: String?) {
        fun clean(text: String?) = text?.trim()?.ifEmpty { null }
        editFlight(id) { it.copy(seat = clean(seat), bookingCode = clean(bookingCode), notes = clean(notes)) }
    }

    override fun setReason(id: String, reason: TravelReason) = editFlight(id) { it.copy(reason = reason) }

    override fun setAlerts(id: String, level: AlertLevel) = editFlight(id) { it.copy(alerts = level) }

    override fun setCountdown(id: String, on: Boolean?) = editFlight(id) { it.copy(countdown = on) }

    private fun editFlight(id: String, how: (Flight) -> Flight) = edit { data ->
        if (isSampleTrip(id)) {
            sampleTrips = sampleTrips.map { if (it.id == id) how(it) else it }
            data
        } else {
            data.copy(flights = data.flights.map { if (it.id == id) how(it) else it })
        }
    }

    private fun isSampleTrip(id: String): Boolean = sampleTrips.any { it.id == id }

    override fun searchAirports(query: String, limit: Int): List<Airport> = airports.value.search(query, limit)
    override fun airport(code: String): Airport? = airports.value.airport(code)

    override fun updateSettings(change: (Settings) -> Settings) = edit { data ->
        val next = change(data.settings)
        // Switching the samples on brings all of them back.
        val hidden = if (next.sampleTrips && !data.settings.sampleTrips) emptySet() else data.hiddenSamples
        data.copy(settings = next, hiddenSamples = hidden)
    }

    // Looking up

    override suspend fun lookUp(number: String, day: LocalDate): LookupResult = withContext(io) {
        loaded.await()
        val from = synchronized(lock) { dataSource }
        when {
            FlightNumber.parse(number) == null -> LookupResult.Failed(Problems.badNumber())
            from == null -> LookupResult.Failed(Problems.off())
            !connectivity.isOnline() -> LookupResult.Failed(Problems.offline())
            else -> attempt { from.flights(number, day) }.fold({ LookupResult.Found(it) }, { LookupResult.Failed(it) })
        }
    }

    override suspend fun alternates(id: String): AlternateFlights.Answer = withContext(io) {
        loaded.await()
        val flight = synchronized(lock) { saved.flights.firstOrNull { it.id == id } } ?: return@withContext AlternateFlights.Answer.Failed(Problems.notFound())
        when (val b = board(flight.departure.airport)) {
            is BoardAnswer.Failed -> AlternateFlights.Answer.Failed(b.problem)
            is BoardAnswer.Found -> AlternateFlights.Answer.Found(AlternateFlights.options(flight, flight.phase == FlightPhase.Cancelled, b.rows, clock.now()))
        }
    }

    override suspend fun board(airport: Airport): BoardAnswer = withContext(io) {
        loaded.await()
        val from = synchronized(lock) { dataSource }
        when {
            from == null -> BoardAnswer.Failed(Problems.off())
            !connectivity.isOnline() -> BoardAnswer.Failed(Problems.offline())
            else -> {
                val asked = attempt { from.departures(airport, clock.now(), AlternateFlights.SEARCH_HOURS) }
                // This service's way to say that nothing leaves in these hours.
                val rows = asked.value ?: if (asked.problem?.kind == FlightProblem.Kind.NotFound) emptyList() else return@withContext BoardAnswer.Failed(asked.problem ?: Problems.unexpected())
                BoardAnswer.Found(rows)
            }
        }
    }

    // Keeping step with your other devices

    /** The flights that are really yours to keep: no sample trips. Waits until they are read. */
    internal suspend fun forSync(): Pair<List<Flight>, Settings> {
        loaded.await()
        return synchronized(lock) { saved.flights.filterNot { it.isSample } to saved.settings }
    }

    /** Puts what a sync made of your flights and settings in their place, in one step, and returns once it is on disk. */
    internal suspend fun applySync(change: (List<Flight>, Settings) -> Pair<List<Flight>, Settings>) {
        edit { data ->
            val (samples, own) = data.flights.partition { it.isSample }
            val (flights, settings) = change(own, data.settings)
            // The same flight from another device can stay under that device's id. What you chose for yours goes with it.
            val stay = flights.mapTo(HashSet()) { it.id }
            val moved = own.filter { it.id !in stay }.mapNotNull { f -> flights.firstOrNull { isTwin(f, it) }?.let { f.id to it.id } }.toMap()
            fun <T> Map<String, T>.moved() = mapKeys { moved[it.key] ?: it.key }
            val kept = if (moved.isEmpty()) settings else settings.copy(wakes = settings.wakes.moved(), addresses = settings.addresses.moved(), trips = settings.trips.renamed(moved))
            data.copy(flights = flights + samples, settings = flights.mapNotNull { it.friendName }.distinct().fold(kept) { s, name -> s.knowing(name) })
        }
        saved()
    }

    private fun isTwin(a: Flight, b: Flight): Boolean {
        fun numbers(f: Flight) = setOfNotNull(f.number, f.operatingNumber).map(FlightNumber::compact).toSet()
        fun day(f: Flight) = f.departure.scheduled.atZone(f.departure.airport.zone).toLocalDate()
        return a.departure.airport.code == b.departure.airport.code && a.friendName == b.friendName && day(a) == day(b) && numbers(a).any(numbers(b)::contains)
    }

    // Whether the server looks flights up

    private fun open(server: String?): Lookups? {
        if (server == null) return null
        val known = readFile(LOOKUPS, LookupsFile.serializer())?.takeIf { it.server == server }
        return Lookups(server, source(server), known?.on == true, known?.let { Instant.ofEpochMilli(it.askedAt) } ?: Instant.EPOCH)
    }

    /** Asks now and then, sooner while it is off, and at once when the reader did something for it. Silent when it fails. */
    private suspend fun askServer(now: Instant, asked: Boolean) {
        val door = synchronized(lock) { lookups } ?: return
        val age = Duration.between(door.askedAt, now)
        val due = when { asked && !door.on -> Duration.ofMinutes(1); door.on -> Duration.ofHours(12); else -> Duration.ofHours(1) }
        if (!age.isNegative && age < due) return
        attempt { door.source.isOn() }.value?.let { noted(it, door) }
    }

    private fun noted(on: Boolean, about: Lookups? = null) {
        val now = clock.now()
        val next = synchronized(lock) {
            val door = lookups?.takeIf { about == null || it.server == about.server } ?: return
            Lookups(door.server, door.source, on, now).also { lookups = it }
        }
        runCatching { files.write(LOOKUPS, KeepskyJson.encodeToString(LookupsFile.serializer(), LookupsFile(next.server, on, now.toEpochMilli()))) }
        publish()
    }

    private class Attempt<T>(val value: T?, val problem: FlightProblem?) {
        inline fun <R> fold(onValue: (T) -> R, onProblem: (FlightProblem) -> R): R =
            @Suppress("UNCHECKED_CAST") if (problem != null) onProblem(problem) else onValue(value as T)
    }

    private suspend fun <T> attempt(call: suspend () -> T): Attempt<T> = try {
        Attempt(call(), null)
    } catch (e: CancellationException) {
        throw e
    } catch (e: FlightDataException) {
        Attempt(null, e.problem)
    } catch (_: Exception) {
        Attempt(null, Problems.unexpected())
    }

    // Keeping them current

    override fun refresh() = refreshAndTell(asked = true)

    /** For coming back to the app or back online. Looks up only what hasn't been checked for a while. */
    fun refreshIfDue() = refreshAndTell(asked = false)

    private fun refreshAndTell(asked: Boolean) {
        scope.launch(io) {
            loaded.await()
            check(asked, tell = true)
        }
    }

    override suspend fun refreshOne(id: String) {
        withContext(io) {
            loaded.await()
            check(asked = true, only = id, tell = true)
        }
    }

    /** For the background worker, which shows what it returns. Everything is saved by then. */
    suspend fun refreshInBackground(): List<Alert> = withContext(io) {
        loaded.await()
        check(asked = false, tell = false).also { writeChanges() }
    }

    /** One check at a time. With [tell] the alerts go out before the next check may start; otherwise they are the caller's to show. */
    private suspend fun check(asked: Boolean, only: String? = null, tell: Boolean): List<Alert> = refreshing.withLock {
        val now = clock.now()
        val online = connectivity.isOnline()
        if (online) askServer(now, asked)
        val (from, data) = synchronized(lock) { dataSource to saved }
        val flights = data.flights.filter { if (only != null) it.id == only else matters(it, now) }
        // A made-up number means nothing to a real source, and the other way round.
        val known = if (from == null || (!asked && now < pausedUntil)) emptyList() else flights.filter { it.isSample == from.isSample }
        val toLookUp = known.filter { if (asked) !wasJustChecked(it, data, now) else isDue(it, data.checkedAt[it.id], now) }
        val toComplete = known.filter { justAdded.remove(it.id) && it !in toLookUp }
        val toLocate = if (positionSource == null) emptyList() else flights.filter { isFlying(it, now) }

        if (!online) {
            val problem = Problems.offline().takeIf { asked || toLookUp.isNotEmpty() }
            publish { it.copy(online = false, problem = problem ?: it.problem) }
            return@withLock emptyList()
        }
        if (toLookUp.isEmpty() && toComplete.isEmpty() && toLocate.isEmpty()) {
            val problem = Problems.off().takeIf { from == null && only != null && flights.isNotEmpty() }
            publish { it.copy(online = true, problem = problem ?: it.problem.takeUnless { p -> p?.kind == FlightProblem.Kind.Offline }) }
            return@withLock emptyList()
        }

        publish { it.copy(online = true, refreshing = true) }
        var problem: FlightProblem? = null
        val alerts = mutableListOf<Alert>()
        try {
            // The flight nearest to now first, in case the limit ends the round.
            for (flight in flights.sortedBy { abs(Duration.between(now, it.departure.best).seconds) }) {
                var next = flight
                val mayAsk = problem == null || problem.kind == FlightProblem.Kind.Server
                if (from != null && mayAsk && (flight in toLookUp || flight in toComplete)) {
                    val answer = if (flight in toLookUp) lookAgain(flight, from) else withPlane(flight, from)
                    next = answer.flight
                    // Not being listed is normal for a flight typed by hand. Said only when the reader asked about this one.
                    if (answer.problem?.kind != FlightProblem.Kind.NotFound || only != null) problem = answer.problem ?: problem
                }
                if (problem?.kind == FlightProblem.Kind.OverLimit) pausedUntil = problem.until ?: (now + LOOKUP_GAP)
                if (problem?.kind == FlightProblem.Kind.Off) noted(on = false)
                if (flight in toLocate) {
                    val fix = attempt { positionSource?.position(next) }.value
                    if (fix != null && (next.position?.reportedAt ?: Instant.EPOCH) < fix.reportedAt) next = next.copy(position = fix)
                }
                if (next != flight) keep(flight, next)?.let(alerts::add)
            }
        } finally {
            // A failure keeps what was on screen, and the time it is from.
            publish { if (toLookUp.isEmpty()) it.copy(refreshing = false) else it.copy(refreshing = false, problem = problem) }
        }
        if (tell && alerts.isNotEmpty()) onAlerts(alerts)
        alerts
    }

    private class Answer(val flight: Flight, val problem: FlightProblem?)

    private suspend fun lookAgain(flight: Flight, from: FlightDataSource): Answer {
        val answer = attempt { from.refresh(flight) }
        val now = clock.now()
        val answered = answer.problem == null || answer.problem.kind == FlightProblem.Kind.NotFound
        if (answered) {
            failedAt -= flight.id
            edit { it.copy(checkedAt = it.checkedAt + (flight.id to now.toEpochMilli())) }
        } else {
            failedAt[flight.id] = now
        }
        val fresh = answer.value ?: return Answer(flight, answer.problem)
        return withPlane(FlightReconciler.merge(flight, fresh, now), from)
    }

    /** Adds where the plane is coming from and what that means for you: from the day before until you leave, and at most every ten minutes. */
    private suspend fun withPlane(flight: Flight, from: FlightDataSource): Answer {
        val now = clock.now()
        val isAhead = !FlightClock.phase(flight, now).hasDeparted && flight.phase != FlightPhase.Cancelled && flight.departure.best <= now + INBOUND_AHEAD
        if (!isAhead) return Answer(flight, null)
        var next = flight
        var problem: FlightProblem? = null
        val last = inboundCheckedAt[flight.id]
        if (flight.aircraft?.registration != null && (last == null || last + LOOKUP_GAP <= now)) {
            inboundCheckedAt[flight.id] = now
            val inbound = attempt { from.inbound(flight) }
            if (inbound.value != null) next = next.copy(inbound = inbound.value)
            // The flight itself is up to date, so only the limit matters: nothing else should be asked for.
            problem = inbound.problem?.takeIf { it.kind == FlightProblem.Kind.OverLimit }
        }
        val around = skies?.let { DelayPredictor.Around(it.weather(next.departure.airport), it.weather(next.arrival.airport), if (next.departure.airport.isAmerican || next.arrival.airport.isAmerican) it.holds() else null) } ?: DelayPredictor.Around()
        return Answer(next.copy(forecast = DelayPredictor.forecast(next, now, around)), problem)
    }

    /** Puts the checked flight back, unless you removed it meanwhile, and says what to tell you about it. */
    private fun keep(before: Flight, checked: Flight): Alert? {
        val now = clock.now()
        val events = FlightReconciler.diff(before, checked, now)
        val unlocked = isEarlyWarningsUnlocked()
        var alert: Alert? = null
        edit { data ->
            val current = data.flights.firstOrNull { it.id == before.id } ?: return@edit data
            // What you wrote while it was checking stays.
            val next = checked.withEvents(events).withYours(current)
            val sent = data.lastSent.toMutableMap()
            alert = AlertPolicy.alert(events, next, before, data.settings, data.settings.earlyWarnings && unlocked, sent, now)
                .let { AlertPolicy.withConnection(it, next, before, data.flights, data.settings, sent, now) }
            data.copy(flights = data.flights.map { if (it.id == next.id) next else it }, lastSent = sent)
        }
        return alert
    }

    // When to look

    private fun matters(f: Flight, now: Instant): Boolean =
        now >= f.departure.best - LOOK_AHEAD && now <= maxOf(f.arrival.best, f.arrival.scheduled) + LOOK_BEHIND

    /** Two taps in a row are one question. */
    private fun wasJustChecked(f: Flight, data: Saved, now: Instant): Boolean =
        data.checkedAt[f.id]?.let { Duration.between(Instant.ofEpochMilli(it), now) < Duration.ofMinutes(1) } == true

    /** Ten minutes around the flight itself; less often while it is far off or over, since lookups have a monthly limit. */
    private fun isDue(f: Flight, checkedAt: Long?, now: Instant): Boolean {
        if (failedAt[f.id]?.let { it + LOOKUP_GAP > now } == true) return false
        if (checkedAt == null) return true
        val arrival = f.arrival.best
        val isOver = f.phase == FlightPhase.Cancelled || (f.phaseIsReported && f.phase.isFinished)
        val gap = when {
            isOver && now > arrival + Duration.ofHours(1) -> return false
            isOver -> Duration.ofMinutes(30)
            now >= f.departure.best - Duration.ofHours(3) -> LOOKUP_GAP
            now >= f.departure.best - Duration.ofHours(24) -> Duration.ofHours(1)
            else -> Duration.ofHours(4)
        }
        return Duration.between(Instant.ofEpochMilli(checkedAt), now) >= gap
    }

    /** From just before it leaves until an hour after it should be in, with a plane we can ask about. */
    private fun isFlying(f: Flight, now: Instant): Boolean = f.phase != FlightPhase.Cancelled && !f.aircraft?.icao24.isNullOrEmpty() &&
        f.arrival.actual == null && now >= minOf(f.departure.scheduled, f.departure.best) - Duration.ofMinutes(15) &&
        now <= maxOf(f.arrival.scheduled, f.arrival.best) + Duration.ofHours(1)

    companion object {
        private const val FLIGHTS = "flights.json"
        private const val SETTINGS = "settings.json"
        private const val ALERTS = "alerts.json"
        private const val LOOKUPS = "lookups.json"
        /** From when everyone brought a key of their own. */
        private const val OLD_KEY = "flight_data_key"
        private val alertsSerializer = MapSerializer(String.serializer(), String.serializer())
        private val LOOKUP_GAP: Duration = Duration.ofMinutes(10)
        private val LOOK_AHEAD: Duration = Duration.ofHours(48)
        private val LOOK_BEHIND: Duration = Duration.ofHours(6)
        private val INBOUND_AHEAD: Duration = Duration.ofHours(25)
        private val LONGEST_FLIGHT: Duration = Duration.ofHours(24)
        private val SAMPLES_LAST: Duration = Duration.ofHours(3)
    }
}

/** One number can fly several legs in a day, so the airport it leaves from counts too. Yours and the same one shared by a friend are two. */
fun isSameFlight(a: Flight, b: Flight): Boolean = sameFlightKeys(a).any(sameFlightKeys(b)::contains)

/** What names a flight: where and on which day it leaves, with each of its numbers. Two that share one are the same flight. */
fun sameFlightKeys(f: Flight): List<String> {
    val day = f.departure.scheduled.atZone(f.departure.airport.zone).toLocalDate()
    val whose = if (f.isFriend) "|friend" else ""
    // One from a logbook without its number is known by where it goes instead.
    if (FlightNumber.parse(f.number) == null) return listOf(sameFlightKey(f.departure.airport, day, null, f.arrival.airport) + whose)
    return listOfNotNull(f.number, f.operatingNumber).map { sameFlightKey(f.departure.airport, day, it, f.arrival.airport) + whose }.distinct()
}

fun sameFlightKey(from: Airport, day: LocalDate, number: String?, to: Airport?): String =
    if (number != null && FlightNumber.parse(number) != null) "${from.code}|$day|${FlightNumber.compact(number)}" else "${from.code}|$day|to ${to?.code}"
