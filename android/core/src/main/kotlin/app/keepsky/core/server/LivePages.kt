package app.keepsky.core.server

import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.model.InstantMillis
import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.store.Clock
import app.keepsky.core.store.SecretStore
import kotlinx.coroutines.CancellationException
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.time.Duration
import java.time.Instant

// One flight as a web page anyone can open in a browser, served by the Keepsky server (backend/src/share.ts).
//
// The app makes a random id, key and token, seals a small summary with the key and sends only that. The link is
// https://<server>/s/<id>#<key>: a browser never sends what follows the #, so the server never has the key. The token
// stays on this phone, among its secrets, and is the only way to change or end the page.

/** A live page this phone made. */
@Serializable
data class LivePage(
    val flightId: String,
    /** 22 characters: 16 random bytes. */
    val id: String,
    /** 43 characters: the 32 bytes the summary is sealed with. */
    val key: String,
    /** 64 hex digits. The server keeps only its SHA-256. */
    val token: String,
    /** The server it is on, which may not be the one in use now. */
    val server: String,
    @Serializable(InstantMillis::class) val endsAt: Instant,
) {
    val link: String get() = "${server.trimEnd('/')}/s/$id#$key"
    /** How the link reads on screen: the rest is a key nobody needs to read. */
    val shortLink: String get() = server.substringAfter("://").trimEnd('/') + "/s/…"

    internal fun seal(plain: ByteArray): String = Sealing.seal(plain, checkNotNull(Sealing.webBytes(key)), bound(id))

    companion object {
        /** It stays up this long after landing. The server keeps to the same. */
        val grace: Duration = Duration.ofHours(6)
        /** The server refuses a landing further ahead than this. */
        val longestAhead: Duration = Duration.ofDays(30)

        fun endOf(f: Flight): Instant = f.arrival.best + grace

        /** Why there can't be a page for this flight now, or null when there can. */
        fun unavailable(f: Flight, now: Instant): String? = when {
            f.isSample -> tr("Sample trips are made up, so they can't have a live page.")
            endOf(f) <= now -> ended()
            Duration.between(now, f.arrival.best) > longestAhead -> tooEarly()
            else -> null
        }

        internal fun ended() = tr("This flight landed more than 6 hours ago, so its live page has ended.")
        internal fun tooEarly() = tr("You can make a live page up to 30 days before the flight lands.")
        internal fun bound(id: String): ByteArray = "contrail-share-v1:$id".toByteArray()

        internal fun make(f: Flight, server: String) =
            LivePage(f.id, Sealing.webText(Sealing.random(16)), Sealing.webText(Sealing.random(32)), Sealing.hex(Sealing.random(32)), server, endOf(f))
    }
}

data class LivePagesState(
    /** A server address is set, so pages can be made. */
    val available: Boolean = false,
    val pages: List<LivePage> = emptyList(),
    /** By the page's id, when this phone last sent it the flight, since the app started. */
    val lastSent: Map<String, Instant> = emptyMap(),
) {
    fun page(flightId: String, now: Instant): LivePage? = pages.firstOrNull { it.flightId == flightId && it.endsAt > now }
}

/** Makes, changes and ends live pages. Each call gives what went wrong, in words, or null. */
interface LivePagesModel {
    val state: StateFlow<LivePagesState>
    suspend fun start(f: Flight): String?
    /** Sends the flight now, changed or not. */
    suspend fun send(f: Flight): String?
    /** Keeps the page in the list while the server can't be reached, so ending it can be tried again. */
    suspend fun stop(flightId: String): String?
}

class LivePagesStore(
    scope: CoroutineScope,
    private val secrets: SecretStore,
    private val clock: Clock,
    private val miles: () -> Boolean,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val api: (url: String) -> KeepskyServer,
) : LivePagesModel {
    private val _state = MutableStateFlow(LivePagesState())
    override val state: StateFlow<LivePagesState> = _state.asStateFlow()

    /** One at a time, so a page can't be sent again while it is being ended. */
    private val working = Mutex()
    private val saved = ListSerializer(LivePage.serializer())
    /** By the page's id, the last summary sent, so an unchanged flight isn't sent again. */
    private val sent = HashMap<String, String>()
    private var server: String? = null
    private var isRead = false

    init {
        scope.launch(io) { work { } }
    }

    /** The server in use, for new pages. The ones there are stay on theirs. */
    fun connect(url: String?) {
        server = url
        _state.update { it.copy(available = url != null) }
    }

    override suspend fun start(f: Flight): String? = work {
        val now = clock.now()
        if (_state.value.page(f.id, now) != null) return@work
        val url = server ?: throw ServerException(tr("Live pages need a Keepsky server."))
        LivePage.unavailable(f, now)?.let { throw ServerException(it) }
        // A server from before live pages answers 404 for all of this.
        if (!api(url).hasLivePages()) throw ServerException(tooOld())
        val page = upload(LivePage.make(f, url), f)
        keep(_state.value.pages.filterNot { it.flightId == f.id } + page)
    }

    override suspend fun send(f: Flight): String? = work {
        val page = _state.value.page(f.id, clock.now()) ?: return@work
        try {
            replace(upload(page, f))
        } catch (e: ServerException) {
            if (e.status == 410) drop(page)
            throw e
        }
    }

    override suspend fun stop(flightId: String): String? = work { end(flightId) }

    /** After every check: sends each page its flight when that changed, and tidies up pages that are over or whose flight you deleted. */
    suspend fun syncAll(flights: List<Flight>) {
        if (isRead && _state.value.pages.isEmpty()) return
        work {
            val now = clock.now()
            for (page in _state.value.pages) {
                val f = flights.firstOrNull { it.id == page.flightId }
                try {
                    when {
                        page.endsAt <= now -> drop(page)
                        f == null -> end(page.flightId)
                        sent[page.id] != summary(f) -> replace(upload(page, f))
                    }
                } catch (e: ServerException) {
                    // Over, or the id belongs to someone else by now. Anything else is tried again after the next check.
                    if (e.status == 410 || e.status == 403) drop(page)
                }
            }
        }
    }

    private suspend fun end(flightId: String) {
        for (page in _state.value.pages.filter { it.flightId == flightId }) {
            if (page.endsAt > clock.now()) api(page.server).deletePage(page.id, page.token)
            drop(page)
        }
    }

    private suspend fun upload(page: LivePage, f: Flight): LivePage {
        val plain = summary(f)
        val ends = try {
            api(page.server).putPage(page.id, page.token, page.seal(plain.toByteArray()), f.arrival.best.epochSecond)
        } catch (e: ServerException) {
            throw ServerException(reason(e), e.status, e.code)
        }
        sent[page.id] = plain
        _state.update { it.copy(lastSent = it.lastSent + (page.id to clock.now())) }
        return page.copy(endsAt = Instant.ofEpochMilli(ends))
    }

    private fun reason(e: ServerException): String = when {
        e.status == 410 -> LivePage.ended()
        e.status == 404 && e.code == "not_found" || e.status == 405 -> tooOld()
        e.status == 503 && e.code == "too_many_shares" -> tr("The server has too many live pages right now. Try again later.")
        e.status == 400 && e.code == "bad_arrival" -> LivePage.tooEarly()
        else -> e.message.orEmpty()
    }

    private fun tooOld() = tr("This server can't make live pages yet. It needs an update.")

    private fun summary(f: Flight): String = KeepskyJson.encodeToString(LiveSummary.serializer(), LiveSummary.of(f, clock.now(), miles()))

    private suspend fun work(block: suspend () -> Unit): String? = withContext(io) {
        working.withLock {
            try {
                read()
                block()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: ServerException) {
                e.message
            }
        }
    }

    private fun read() {
        if (isRead) return
        val text = secrets.read(NAME)
        // Only these tokens can end the pages, so they are never written over while they can't be opened.
        if (text == null && secrets.has(NAME)) throw ServerException(tr("This phone can't open its saved keys right now. Try again in a moment."))
        val pages = text?.let { runCatching { KeepskyJson.decodeFromString(saved, it) }.getOrNull() }.orEmpty()
        isRead = true
        _state.update { it.copy(pages = pages) }
    }

    private fun replace(page: LivePage) = keep(_state.value.pages.map { if (it.id == page.id) page else it })

    private fun drop(page: LivePage) {
        sent -= page.id
        _state.update { it.copy(lastSent = it.lastSent - page.id) }
        keep(_state.value.pages.filterNot { it.id == page.id })
    }

    private fun keep(pages: List<LivePage>) {
        if (pages == _state.value.pages) return
        secrets.write(NAME, if (pages.isEmpty()) null else KeepskyJson.encodeToString(saved, pages))
        _state.update { it.copy(pages = pages) }
    }

    private companion object {
        const val NAME = "live_pages"
    }
}
