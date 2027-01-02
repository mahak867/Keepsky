package app.keepsky.core.server

import app.keepsky.core.flight.FlightStore
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.InstantMillis
import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.store.Clock
import app.keepsky.core.store.FileStore
import app.keepsky.core.store.SecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant

data class DeviceSyncState(
    /** False until the saved key has been looked for. */
    val loaded: Boolean = false,
    /** A server address is set. */
    val available: Boolean = false,
    /** What your other device takes over, "CS1-…". Null while this phone isn't syncing. */
    val key: String? = null,
    val syncing: Boolean = false,
    val lastSync: Instant? = null,
    val problem: String? = null,
)

/** The same flights and settings on your own devices, iPhones included. Off until you make a key or bring one along. */
interface DeviceSyncModel {
    val state: StateFlow<DeviceSyncState>
    suspend fun createKey()
    /** False when [text] isn't such a key. */
    suspend fun join(text: String): Boolean
    suspend fun syncNow()
    /** Forgets the key on this phone. The server and your other devices keep what they have. */
    suspend fun leave()
    /** Deletes what the server holds for this key, then forgets it here. False when that didn't work. */
    suspend fun deleteFromServer(): Boolean
}

class DeviceSync(
    scope: CoroutineScope,
    private val flights: FlightStore,
    private val files: FileStore,
    private val secrets: SecretStore,
    private val clock: Clock,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val api: (url: String) -> KeepskyServer,
) : DeviceSyncModel {
    /** What was agreed with one server under one key. With another of either everything starts over. */
    @Serializable
    private data class Notes(
        val server: String = "",
        val version: Int = 0,
        val ledger: SyncLedger = SyncLedger(),
        @Serializable(InstantMillis::class) val lastSync: Instant? = null,
    )

    private val _state = MutableStateFlow(DeviceSyncState())
    override val state: StateFlow<DeviceSyncState> = _state.asStateFlow()
    private val working = Mutex()
    private var server: String? = null
    private var key: SyncKey? = null
    private var isRead = false
    private var notes = Notes()
    private var lastRun: Instant = Instant.EPOCH

    init {
        scope.launch(io) { working.withLock { read() } }
    }

    fun connect(url: String?) {
        server = url
        _state.update { it.copy(available = url != null, problem = null) }
    }

    override suspend fun createKey() = change { if (key == null) use(SyncKey.make()) }

    override suspend fun join(text: String): Boolean {
        val given = SyncKey.read(text) ?: return false
        change { use(given) }
        return true
    }

    override suspend fun leave() = change { use(null) }

    override suspend fun deleteFromServer(): Boolean = withContext(io) {
        working.withLock {
            read()
            val done = attempt { url, k -> api(url).deleteData(k.token) }
            if (done) use(null)
            done
        }
    }

    override suspend fun syncNow() = sync(asked = true)

    /** After a check, and when the app comes back. At most once a minute. */
    suspend fun syncIfDue() = sync(asked = false)

    /** Sends what changes here soon after, a few edits at a time. */
    suspend fun follow(changes: Flow<*>) = changes.conflate().collect {
        delay(maxOf(SETTLE, Duration.between(clock.now(), lastRun + PAUSE)).toMillis())
        if (key != null && server != null && hasNews()) sync(asked = false)
    }

    private suspend fun hasNews(): Boolean = withContext(io) {
        val (mine, settings) = flights.forSync()
        SyncMerge.local(mine, settings, notesFor(server.orEmpty()).ledger, seconds()).changed
    }

    private suspend fun sync(asked: Boolean) = withContext(io) {
        working.withLock {
            read()
            if (!asked && clock.now() < lastRun + PAUSE) return@withLock
            if (server == null || key == null) return@withLock
            lastRun = clock.now()
            _state.update { it.copy(syncing = true) }
            try {
                attempt(::run)
            } finally {
                _state.update { it.copy(syncing = false) }
            }
            Unit
        }
    }

    private suspend fun run(url: String, key: SyncKey) {
        val at = api(url)
        val known = notesFor(url)
        val remote = at.syncVersion(key.token)
        val (sent, sentSettings) = flights.forSync()
        val local = SyncMerge.local(sent, sentSettings, known.ledger, seconds())
        if (!local.changed && remote == known.version) { keep(known.copy(lastSync = clock.now())); return }

        var (version, blob) = at.getSync(key.token)
        for (go in 1..TRIES) {
            val theirs = blob?.let { b -> key.open(b)?.let(SyncDocument::decode) ?: throw ServerException(tr("Couldn't decrypt the synced data. Check that every device uses the same sync key.")) }
            val merged = SyncMerge.merge(local.document, theirs ?: SyncDocument())
            try {
                val now = at.putSync(key.token, version, key.seal(merged.encode()))
                var ledger = local.ledger
                // What was added or edited here while the server answered is kept, and goes with the next sync.
                flights.applySync { mine, settings -> SyncMerge.apply(merged, mine, settings, sent, sentSettings).let { ledger = it.ledger; it.flights to it.settings } }
                keep(Notes(url, now, ledger, clock.now()))
                return
            } catch (e: SyncConflict) {
                if (go == TRIES) throw e
                version = e.version
                blob = e.blob
            }
        }
    }

    private suspend fun attempt(block: suspend (String, SyncKey) -> Unit): Boolean {
        val url = server ?: return false
        val k = key ?: return false
        return try {
            block(url, k)
            _state.update { it.copy(problem = null) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: ServerException) {
            _state.update { it.copy(problem = e.message) }
            false
        }
    }

    private suspend fun change(block: () -> Unit) = withContext(io) {
        working.withLock {
            read()
            // Never a new key over one that is only shut for now.
            if (isRead) block() else _state.update { it.copy(problem = tr("This phone can't open its saved keys right now. Try again in a moment.")) }
        }
    }

    private fun use(next: SyncKey?) {
        secrets.write(KEY, next?.text)
        key = next
        lastRun = Instant.EPOCH
        notes = Notes()
        files.delete(NOTES)
        show()
    }

    /** The key may be there and not open right now. Then this phone waits instead of asking for a new one. */
    private fun read() {
        if (isRead) return
        val text = secrets.read(KEY)
        if (text == null && secrets.has(KEY)) return
        key = text?.let(SyncKey::read)
        notes = files.read(NOTES)?.let { runCatching { KeepskyJson.decodeFromString(Notes.serializer(), it) }.getOrNull() } ?: Notes()
        isRead = true
        show()
    }

    private fun notesFor(url: String) = if (notes.server == url) notes else Notes(url)

    private fun keep(next: Notes) {
        notes = next
        files.write(NOTES, KeepskyJson.encodeToString(Notes.serializer(), next))
        show()
    }

    private fun show() = _state.update { it.copy(loaded = true, key = key?.text, lastSync = notes.lastSync, problem = if (key == null) null else it.problem) }

    private fun seconds() = clock.now().toEpochMilli() / 1000.0

    private companion object {
        const val KEY = "sync_key"
        const val NOTES = "sync.json"
        const val TRIES = 3
        val PAUSE: Duration = Duration.ofMinutes(1)
        val SETTLE: Duration = Duration.ofSeconds(4)
    }
}
