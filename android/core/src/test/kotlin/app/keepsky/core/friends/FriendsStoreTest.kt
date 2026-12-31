package app.keepsky.core.friends

import app.keepsky.core.feed.FeedApi
import app.keepsky.core.feed.FeedException
import app.keepsky.core.feed.FeedProblem.Kind
import app.keepsky.core.feed.FeedProblems
import app.keepsky.core.feed.FeedSource
import app.keepsky.core.feed.FeedStore
import app.keepsky.core.feed.SampleFeedApi
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.at
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightSource
import app.keepsky.core.store.Clock
import app.keepsky.core.store.MemoryFileStore
import app.keepsky.core.store.MemorySecretStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The made-up friends standing in for the server, with a log and with answers that can be refused or held back. */
private class FakeFriends(private val real: FriendsApi) : FriendsApi {
    val log = mutableListOf<String>()
    val cards = mutableListOf<CompareCard>()
    var refuse: FeedException? = null
    var hold: CompletableDeferred<Unit>? = null

    private suspend fun <T> on(call: String, work: suspend () -> T): T {
        log += call
        hold?.let { hold = null; it.await() }
        refuse?.let { throw it }
        return work()
    }

    override suspend fun friends() = on("list") { real.friends() }
    override suspend fun newInvite() = on("invite") { real.newInvite() }
    override suspend fun whoInvites(code: String) = on("who $code") { real.whoInvites(code) }
    override suspend fun askToConnect(code: String) = on("ask $code") { real.askToConnect(code) }
    override suspend fun answer(id: String, yes: Boolean) = on("answer $id $yes") { real.answer(id, yes) }
    override suspend fun sendTotals(card: CompareCard) = on("card") { cards += card; real.sendTotals(card) }
    override suspend fun comparison(id: String) = on("compare $id") { real.comparison(id) }
    override suspend fun agreeToCompare(id: String, card: CompareCard) = on("agree $id") { cards += card; real.agreeToCompare(id, card) }
    override suspend fun stopComparing(id: String) = on("stop $id") { real.stopComparing(id) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class FriendsStoreTest {
    private class Feed(real: FeedApi, override val friends: FriendsApi?) : FeedApi by real

    private inner class Rig(val test: TestScope, signedIn: Boolean) {
        val clock = Clock { Instant.parse("2026-12-24T12:00:00Z").plusMillis(test.testScheduler.currentTime) }
        val files = MemoryFileStore()
        val secrets = MemorySecretStore()
        var online = true
        val people = SampleFeedApi(clock, signedIn)
        val server = FakeFriends(people.friends)
        var old = false
        var flights = listOf(flight(source = FlightSource.Manual))
        private var scope: CoroutineScope? = null
        lateinit var feed: FeedStore
        lateinit var store: FriendsStore

        fun launch(source: FeedSource = FeedSource.Server("https://feed.example.com")) {
            scope?.cancel()
            val dispatcher = StandardTestDispatcher(test.testScheduler)
            val scope = CoroutineScope(dispatcher + Job()).also { scope = it }
            feed = FeedStore(scope, files, secrets, clock, { online }, dispatcher, { 1.0 }) { _, key ->
                key.token()
                Feed(people, server.takeIf { !old })
            }
            feed.agreeToRules()
            store = FriendsStore(scope, feed, files, clock, dispatcher) { flights }
            feed.connect(source)
            test.advanceUntilIdle()
        }

        fun refresh() { store.refresh(); test.advanceUntilIdle() }
        fun close() { scope?.cancel() }
        val state get() = store.state.value
        fun comparing(id: String) = state.friend(id)?.comparing
    }

    private fun friends(signedIn: Boolean = true, block: suspend TestScope.(Rig) -> Unit) = runTest {
        val rig = Rig(this, signedIn)
        try {
            block(rig)
        } finally {
            rig.close()
        }
    }

    private fun refusal(status: Int, code: String) = FriendProblems.of(FeedException(FeedProblems.of(status, code, null, Instant.EPOCH), code))
    private val dead get() = FeedException(FeedProblems.offline)

    @Test fun `asks nothing before a screen does`() = friends { rig ->
        rig.launch()
        assertEquals(emptyList<String>(), rig.server.log)
        rig.refresh()
        assertEquals(listOf("sample-ana", "sample-mei", "sample-kenji"), rig.state.list!!.friends.map { it.id })
        assertEquals("sample-sam", rig.state.list!!.requests.single().id)
        assertFalse(rig.state.loading)
    }

    @Test fun `without an account there is no list, and joining brings one`() = friends(signedIn = false) { rig ->
        rig.launch()
        rig.refresh()
        assertNull(rig.state.list)
        assertEquals(Kind.SignedOut, rig.store.makeInvite()!!.kind)
        assertEquals(emptyList<String>(), rig.server.log)
        rig.feed.setDisplayName("Test")
        advanceUntilIdle()
        assertNotNull(rig.state.list)
    }

    @Test fun `sends totals only for someone who compares, and once`() = friends { rig ->
        rig.launch()
        rig.refresh()
        // Ana already compares, so the server gets this phone's figures.
        assertEquals(1, rig.server.cards.size)
        assertEquals(1, rig.server.cards.single().all.flights)
        rig.refresh()
        rig.store.becameActive()
        advanceUntilIdle()
        assertEquals(1, rig.server.cards.size)
        rig.flights += flight(id = "f2", departs = at("2026-07-01T10:00:00Z"), source = FlightSource.Manual)
        rig.store.becameActive()
        advanceUntilIdle()
        assertEquals(2, rig.server.cards.last().all.flights)

        assertNull(rig.store.stop("sample-ana"))
        assertNull(rig.store.stop("sample-mei"))
        advanceUntilIdle()
        rig.flights = emptyList<Flight>()
        rig.store.becameActive()
        advanceUntilIdle()
        assertEquals(2, rig.server.cards.size)
    }

    @Test fun `both have to say yes`() = friends { rig ->
        rig.launch()
        rig.refresh()
        assertEquals("not_comparing", (rig.store.comparison("sample-kenji").exceptionOrNull() as FeedException).code)
        assertEquals(Comparing.Asked, rig.store.agree("sample-kenji").getOrThrow())
        assertEquals(Comparing.Asked, rig.comparing("sample-kenji"))
        assertEquals("not_comparing", (rig.store.comparison("sample-kenji").exceptionOrNull() as FeedException).code)
        assertEquals(Comparing.On, rig.store.agree("sample-mei").getOrThrow())
        advanceUntilIdle()
        assertNotNull(rig.state.friend("sample-mei")!!.totals)
        assertEquals("Mei Tan", rig.store.comparison("sample-mei").getOrThrow().friend.displayName)
        assertNull(rig.store.stop("sample-mei"))
        assertEquals(Comparing.Off, rig.comparing("sample-mei"))
        assertNull(rig.state.friend("sample-mei")!!.totals)
    }

    @Test fun `a yes adds a friend, a no only takes the question away`() = friends { rig ->
        rig.launch()
        rig.refresh()
        assertNull(rig.store.answer("sample-sam", yes = true))
        assertEquals("sample-sam", rig.state.list!!.friends.first().id)
        assertEquals(emptyList<FriendRequest>(), rig.state.list!!.requests)
        advanceUntilIdle()
        // They follow each other now, and the feed knows it too.
        assertTrue("sample-sam" in rig.feed.state.value.followingIds)
        assertNull(rig.store.remove("sample-sam"))
        advanceUntilIdle()
        assertNull(rig.state.friend("sample-sam"))
        assertFalse("sample-sam" in rig.feed.state.value.followingIds)
    }

    @Test fun `an invite stays on show until a new one stops it`() = friends { rig ->
        rig.launch()
        rig.refresh()
        assertNull(rig.store.makeInvite())
        advanceUntilIdle()
        assertEquals("HR7M-2QXK", rig.state.list!!.invite!!.code)
        assertEquals("Priya S", rig.store.whoInvites("ABCD-2345").getOrThrow().person.displayName)
        assertFalse(rig.store.askToConnect("ABCD-2345").getOrThrow())
    }

    @Test fun `offline the last list is there, marked, without its invite`() = friends { rig ->
        rig.launch()
        rig.refresh()
        rig.store.makeInvite()
        advanceUntilIdle()
        rig.server.log.clear()
        rig.online = false
        rig.server.refuse = dead
        rig.launch()
        assertEquals(3, rig.state.list!!.friends.size)
        assertTrue(rig.state.stale)
        assertNull(rig.state.list!!.invite)
        rig.refresh()
        assertEquals(Kind.Offline, rig.state.problem!!.kind)
        assertEquals(3, rig.state.list!!.friends.size)
        assertEquals(Kind.Offline, rig.store.stop("sample-ana")!!.kind)
        assertEquals(Comparing.On, rig.comparing("sample-ana"))
        // Back again, and nothing is stale any more. The same totals aren't sent twice, not even by a new start.
        rig.online = true
        rig.server.refuse = null
        rig.server.log.clear()
        rig.refresh()
        assertFalse(rig.state.stale)
        assertNull(rig.state.problem)
        assertEquals(listOf("list"), rig.server.log)
    }

    @Test fun `deleting the account takes the saved friends along`() = friends { rig ->
        rig.launch()
        rig.refresh()
        assertNotNull(rig.files.read("friends.json"))
        assertNull(rig.feed.deleteAccount())
        advanceUntilIdle()
        assertNull(rig.files.read("friends.json"))
        assertNull(rig.state.list)
    }

    @Test fun `sample friends are never saved, and leave the real ones alone`() = friends { rig ->
        rig.launch()
        rig.refresh()
        val kept = rig.files.read("friends.json")
        rig.feed.connect(FeedSource.Sample)
        advanceUntilIdle()
        assertNotNull(rig.state.list)
        rig.store.agree("sample-kenji")
        advanceUntilIdle()
        rig.feed.connect(FeedSource.None)
        advanceUntilIdle()
        assertNull(rig.state.list)
        assertEquals(kept, rig.files.read("friends.json"))
    }

    @Test fun `made-up friends compare with the sample trips, real ones never do`() = friends { rig ->
        rig.flights = listOf(flight(source = FlightSource.Sample), flight(id = "own", source = FlightSource.Manual), flight(id = "own2", source = FlightSource.Manual))
        rig.launch()
        assertEquals(2, rig.store.myCard().all.flights)
        rig.feed.connect(FeedSource.Sample)
        advanceUntilIdle()
        assertEquals(1, rig.store.myCard().all.flights)
        assertEquals(1, rig.store.comparison("sample-ana").getOrThrow().me.all.flights)
    }

    @Test fun `a refusal that means the list is behind loads it again`() = friends { rig ->
        rig.launch()
        rig.refresh()
        rig.server.log.clear()
        rig.server.refuse = refusal(402, "premium_needed")
        val e = rig.store.agree("sample-kenji").exceptionOrNull() as FeedException
        assertEquals("premium_needed", e.code)
        rig.server.refuse = null
        advanceUntilIdle()
        assertEquals(listOf("agree sample-kenji", "list"), rig.server.log)
        assertEquals(Comparing.Off, rig.comparing("sample-kenji"))
    }

    @Test fun `an answer from before a change never lands on it`() = friends { rig ->
        rig.launch()
        rig.refresh()
        val gate = CompletableDeferred<Unit>()
        rig.server.hold = gate
        rig.store.refresh()
        testScheduler.runCurrent()
        val stopped = async { rig.store.stop("sample-ana") }
        advanceUntilIdle()
        assertNull(stopped.await())
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(Comparing.Off, rig.comparing("sample-ana"))
    }

    @Test fun `a server from before friends says so`() = friends { rig ->
        rig.old = true
        rig.launch()
        rig.refresh()
        assertEquals("Your Keepsky server can't connect friends yet. Update it to the latest version.", rig.state.problem!!.message)
    }
}
