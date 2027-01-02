package app.keepsky.core.friends

import app.keepsky.core.feed.FeedAvailability
import app.keepsky.core.feed.FeedDisk
import app.keepsky.core.feed.FeedException
import app.keepsky.core.feed.FeedStore
import app.keepsky.core.feed.Limit
import app.keepsky.core.feed.Outcome
import app.keepsky.core.model.Flight
import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.store.Clock
import app.keepsky.core.store.FileStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * Friends with a feed account, and what you can do with them: connect, answer, compare, stop. It uses the [feed]'s
 * server and account, and starts over when either changes. [scope] is the feed's own thread. Nothing is asked of the
 * server before a screen calls [refresh], except new totals for someone who already compares.
 */
class FriendsStore(
    private val scope: CoroutineScope,
    private val feed: FeedStore,
    private val files: FileStore,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
    /** Your flights, once they are read from the phone. */
    private val flights: suspend () -> List<Flight>,
) : FriendsModel {
    @Serializable
    private data class Saved(val account: String, val list: FriendsList? = null, val sent: CompareCard? = null, val sharing: Boolean = false)

    private val mutableState = MutableStateFlow(FriendsState())
    override val state: StateFlow<FriendsState> = mutableState.asStateFlow()

    /** Whose list this is: another account on this phone has other friends. */
    private var account: String? = null
    private var sample = false
    /** This account compares with someone, so totals may be sent. */
    private var sharing = false
    /** The totals last sent, so the same ones aren't sent twice. */
    private var sent: CompareCard? = null
    private var loading: Job? = null
    /** A screen has asked for the list, so a change of account brings the new one's. */
    private var wanted = false
    private val writing = Mutex()

    init {
        scope.launch {
            feed.state.onEach { if (it.availability == FeedAvailability.Checking && it.account == null) mutableState.value = FriendsState() }
                .filter { it.availability != FeedAvailability.Checking || it.account != null }
                .map { it.account?.id to (it.availability == FeedAvailability.Sample) }
                .distinctUntilChanged().collect { (id, made) -> open(id, made) }
        }
    }

    private suspend fun open(id: String?, made: Boolean) {
        val wasSample = sample
        loading?.cancel()
        account = id
        sample = made
        sharing = false
        sent = null
        mutableState.value = FriendsState()
        if (made && id != null) return refresh()
        if (id == null) {
            // Not when only sample mode ended: that says nothing about the account.
            if (!wasSample && feed.state.value.availability == FeedAvailability.Ready) save()
            return
        }
        if (wanted) refresh()
        val saved = withContext(io) { files.read(FeedDisk.FRIENDS)?.let { runCatching { KeepskyJson.decodeFromString<Saved>(it) }.getOrNull() } }
        if (account != id || saved?.account != id) return
        if (state.value.list == null) {
            sharing = saved.sharing
            sent = saved.sent
            // A code is only good while the server says so, and an old one would send friends nowhere.
            mutableState.update { it.copy(list = saved.list?.copy(invite = null), stale = saved.list != null) }
        }
        // Not waited for: another account may come meanwhile.
        becameActive()
    }

    /** The app came to the front: someone who compares gets the flights that landed since. */
    fun becameActive() { scope.launch { sendTotalsIfChanged() } }

    override fun refresh() {
        wanted = true
        val id = account ?: return
        loading?.cancel()
        loading = scope.launch {
            mutableState.update { it.copy(loading = true) }
            val answer = feed.friends(Limit.Read) { friends() }
            if (account != id) return@launch
            answer.fold({ fresh ->
                mutableState.value = FriendsState(fresh)
                sharing = fresh.sharing
                if (!sharing) sent = null
                save()
                sendTotalsIfChanged()
            }) { e -> mutableState.update { it.copy(loading = false, problem = (e as FeedException).problem) } }
        }
    }

    override suspend fun myCard(): CompareCard {
        val made = sample
        val all = flights()
        return withContext(io) { FriendRules.card(all, clock.now(), samples = made) }
    }

    /** Quiet: when it doesn't get through, the next visit tries again. */
    private suspend fun sendTotalsIfChanged() {
        val id = account
        if (!sharing || id == null) return
        val card = myCard()
        if (!sharing || account != id || card == sent) return
        if (feed.friends(Limit.FriendChange) { sendTotals(card) }.isSuccess && account == id && sharing) {
            sent = card
            save()
        }
    }

    // Connecting

    override suspend fun makeInvite(): Outcome = change(Limit.FriendInvite, { newInvite() }) { made -> edit { it.copy(invite = made) } }.problem()

    override suspend fun whoInvites(code: String): Result<InvitePerson> = feed.friends(Limit.FriendCode) { whoInvites(code) }

    override suspend fun askToConnect(code: String): Result<Boolean> = change(Limit.FriendCode, { askToConnect(code) }) { now -> if (now) feed.followsChanged() }

    override suspend fun answer(id: String, yes: Boolean): Outcome {
        val asker = state.value.list?.requests?.firstOrNull { it.id == id }
        return change(Limit.FriendChange, { answer(id, yes) }) {
            edit { l ->
                val added = if (yes && asker != null && l.friends.none { it.id == id }) listOf(Friend(id, asker.displayName, asker.avatar)) else emptyList()
                l.copy(requests = l.requests.filterNot { it.id == id }, friends = added + l.friends)
            }
            if (yes) feed.followsChanged()
        }.problem()
    }

    override suspend fun remove(id: String): Outcome {
        feed.setFollowing(id, false)?.let { return it }
        changed { edit { l -> l.copy(friends = l.friends.filterNot { it.id == id }) } }
        return null
    }

    // Comparing

    override suspend fun comparison(id: String): Result<FriendComparison> = feed.friends(Limit.Read) { comparison(id) }

    override suspend fun agree(id: String): Result<Comparing> {
        val card = myCard()
        return change(Limit.FriendChange, { agreeToCompare(id, card) }) { now ->
            sharing = true
            sent = card
            edit { it.with(id, now).copy(sharing = true) }
        }
    }

    override suspend fun stop(id: String): Outcome = change(Limit.FriendChange, { stopComparing(id) }) { edit { it.with(id, Comparing.Off) } }.problem()

    private fun FriendsList.with(id: String, now: Comparing) =
        copy(friends = friends.map { if (it.id == id) it.copy(comparing = now, totals = it.totals.takeIf { now == Comparing.On }) else it })

    /** Does one thing on the server, shows it at once, and then asks for the whole list again. */
    private suspend fun <T> change(limit: Limit, work: suspend FriendsApi.() -> T, shown: (T) -> Unit): Result<T> {
        val id = account
        // In the store's own scope: a person who leaves the screen meanwhile still finds here what the server did.
        return scope.async {
            val result = feed.friends(limit, work)
            // Also after a refusal: it often means the list here is behind.
            if (account == id) result.fold({ changed { shown(it) } }) { e ->
                if ((e as FeedException).code in BEHIND) refresh()
            }
            result
        }.await()
    }

    private fun changed(show: () -> Unit) {
        show()
        scope.launch { save() }
        refresh()
    }

    private fun edit(change: (FriendsList) -> FriendsList) = mutableState.update { s -> s.copy(list = s.list?.let(change)) }

    private fun <T> Result<T>.problem(): Outcome = (exceptionOrNull() as FeedException?)?.problem

    /** Keeps what is on show for the next start, or removes it when there is no account any more. Made-up friends are never kept. */
    private suspend fun save() {
        if (sample) return
        writing.withLock {
            val now = account?.let { Saved(it, state.value.list, sent, sharing) }
            withContext(io) {
                // A full disk only costs the saved copy.
                runCatching { if (now == null) files.delete(FeedDisk.FRIENDS) else files.write(FeedDisk.FRIENDS, KeepskyJson.encodeToString(now)) }
            }
        }
    }

    private companion object {
        val BEHIND = setOf(FriendProblems.PREMIUM, FriendProblems.GONE, FriendProblems.NOT_COMPARING, FriendProblems.NO_REQUEST)
    }
}
