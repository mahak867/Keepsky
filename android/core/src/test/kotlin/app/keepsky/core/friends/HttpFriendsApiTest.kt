package app.keepsky.core.friends

import app.keepsky.core.feed.FeedException
import app.keepsky.core.feed.FeedKey
import app.keepsky.core.feed.FeedProblem.Kind
import app.keepsky.core.feed.HttpFeedApi
import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.store.Clock
import app.keepsky.core.store.MemorySecretStore
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The routes of backend/src/friends.ts: what they are sent and what they answer, word for word. */
class HttpFriendsApiTest {
    private val server = MockWebServer()
    private val origin get() = server.url("/").toString().trimEnd('/')
    private val key = FeedKey(MemorySecretStore(), "https://feed.example.com")
    private val api: FriendsApi by lazy { HttpFeedApi(origin, key::token, OkHttpClient(), Clock { Instant.parse("2026-12-31T12:00:00Z") }).friends }
    private val id = "AbCdEfGhIjKlMnOpQrStUv"
    private val card = CompareCard(FriendTotals(10, 10_000, 20, 2, 5, 6_731), CompareCard.Year(2026, 1, 1_000, 2, 1, 2, 1_000), listOf("India", "Singapore"))

    @After fun stop() = server.shutdown()

    private fun answer(body: String, status: Int = 200, vararg headers: Pair<String, String>) =
        server.enqueue(MockResponse().setResponseCode(status).setBody(body).apply { headers.forEach { (k, v) -> setHeader(k, v) } })

    private fun asked(method: String, path: String, body: String? = null) {
        val r: RecordedRequest = server.takeRequest()
        assertEquals("$method $path", "${r.method} ${r.path}")
        assertEquals("Bearer ${key.token()}", r.getHeader("Authorization"))
        if (body != null) assertEquals(KeepskyJson.parseToJsonElement(body), KeepskyJson.parseToJsonElement(r.body.readUtf8()))
    }

    private fun refused(block: suspend FriendsApi.() -> Unit): FeedException = runBlocking {
        try {
            api.block()
            throw AssertionError("should have failed")
        } catch (e: FeedException) {
            e
        }
    }

    @Test fun `reads the list`() = runBlocking {
        val totals = """{"flights":62,"km":84210,"hours":118,"countries":14,"airports":27,"longestKm":7190}"""
        answer(
            """{"friends":[{"id":"$id","displayName":"Priya S","avatar":{"url":"$origin/ph/x/full?exp=1&sig=2","thumbURL":null},"comparing":"on","totals":$totals},
              {"id":"b","displayName":"Ana","avatar":null,"comparing":"asks","totals":null},{"id":"c","displayName":"Mei","avatar":null,"comparing":"asked","totals":null},
              {"id":"d","displayName":"Kenji","avatar":null,"comparing":"off","totals":null}],
              "requests":[{"id":"e","displayName":"Sam Rivera","avatar":null,"via":"link"}],
              "invite":{"code":"HR7M-2QXK","expiresAt":1900000000000,"url":"https://keepsky.mahakf.xyz/f/HR7M2QXK"},"mayAsk":false,"sharing":true}""",
        )
        val list = api.friends()
        asked("GET", "/v1/social/friends")
        assertEquals(listOf(Comparing.On, Comparing.Asks, Comparing.Asked, Comparing.Off), list.friends.map { it.comparing })
        assertEquals(84_210, list.friends[0].totals!!.km)
        assertNull(list.friends[1].totals)
        assertEquals("Sam", list.requests.single().firstName)
        assertEquals("https://keepsky.mahakf.xyz/f/HR7M2QXK", list.invite!!.link)
        assertFalse(list.mayAsk)
        assertTrue(list.sharing)
        // Nobody yet, and a server that doesn't know its web address.
        answer("""{"friends":[],"requests":[],"invite":null,"mayAsk":true,"sharing":false}""")
        assertEquals(FriendsList(mayAsk = true), api.friends())
        answer("""{"invite":{"code":"HR7M-2QXK","expiresAt":1900000000000}}""")
        assertNull(api.newInvite().link)
    }

    @Test fun `only a secure web address is a link`() {
        for (url in listOf("javascript:alert(1)", "http://keepsky.mahakf.xyz/f/HR7M2QXK", "https://", "nonsense")) assertNull(url, FriendInvite("HR7M-2QXK", 0.0, url).link)
    }

    @Test fun `connecting asks what the server expects`() = runBlocking {
        answer("""{"invite":{"code":"HR7M-2QXK","expiresAt":1900000000000,"url":"https://keepsky.mahakf.xyz/f/HR7M2QXK"}}""")
        assertEquals("HR7M-2QXK", api.newInvite().code)
        asked("POST", "/v1/social/friends/invite")
        answer("""{"person":{"id":"$id","displayName":"Omar Haddad","avatar":null},"friends":false}""")
        assertEquals("Omar Haddad", api.whoInvites("https://keepsky.mahakf.xyz/f/hr7m2qxk").person.displayName)
        asked("GET", "/v1/social/friends/invites/HR7M2QXK")
        answer("""{"state":"asked"}""")
        assertFalse(api.askToConnect("HR7M-2QXK"))
        asked("POST", "/v1/social/friends/requests", """{"code":"HR7M2QXK","via":"code"}""")
        answer("""{"state":"friends"}""")
        assertTrue(api.askToConnect("HR7M-2QXK"))
        server.takeRequest()
        answer("""{"friends":true}""")
        api.answer(id, yes = true)
        asked("PUT", "/v1/social/friends/requests/$id")
        answer("""{"friends":false}""")
        api.answer(id, yes = false)
        asked("DELETE", "/v1/social/friends/requests/$id")
    }

    @Test fun `comparing sends the card and nothing else`() = runBlocking {
        val sent = """{"card":{"all":{"flights":10,"km":10000,"hours":20,"countries":2,"airports":5,"longestKm":6731},
            "year":{"year":2026,"flights":1,"km":1000,"hours":2,"countries":1,"airports":2,"longestKm":1000},"countries":["India","Singapore"]}}"""
        answer("""{"comparing":"asked"}""")
        assertEquals(Comparing.Asked, api.agreeToCompare(id, card))
        asked("PUT", "/v1/social/friends/$id/compare", sent)
        answer("""{"saved":true}""")
        api.sendTotals(card)
        asked("PUT", "/v1/social/friends/card", sent)
        answer("""{"comparing":"off"}""")
        api.stopComparing(id)
        asked("DELETE", "/v1/social/friends/$id/compare")
    }

    @Test fun `reads a comparison`() = runBlocking {
        val t = """{"flights":1,"km":2,"hours":3,"countries":4,"airports":5,"longestKm":6}"""
        answer("""{"friend":{"id":"$id","displayName":"Priya S","avatar":null},"year":2026,"me":{"all":$t,"year":$t},"them":{"all":$t,"year":null},"bothBeenTo":["India"]}""")
        val c = api.comparison(id)
        asked("GET", "/v1/social/friends/$id/compare")
        assertEquals(6, c.me.year!!.longestKm)
        assertNull(c.them.year)
        assertEquals(listOf("India"), c.bothBeenTo)
    }

    @Test fun `refusals say what happened`() {
        fun said(status: Int, code: String, vararg headers: Pair<String, String>): Pair<Kind, String> {
            answer("""{"error":"$code"}""", status, *headers)
            return refused { friends() }.problem.let { it.kind to it.message }
        }
        assertEquals("That code doesn't work any more. Ask your friend for a new one.", said(404, "invite_invalid").second)
        assertEquals("That's your own code. Send it to a friend.", said(400, "own_invite").second)
        assertEquals("They took that back.", said(404, "request_not_found").second)
        assertEquals("You two aren't connected any more.", said(404, "friend_not_found").second)
        assertEquals("You two aren't comparing any more.", said(404, "not_comparing").second)
        assertEquals("Starting a comparison is part of Keepsky Premium.", said(402, "premium_needed").second)
        assertEquals(Kind.Refused to "Too many people are waiting for them right now. Try again later.", said(429, "too_many_requests_waiting"))
        assertEquals(Kind.Refused to "Your Keepsky server can't connect friends yet. Update it to the latest version.", said(404, "not_found"))
        assertEquals(Kind.RateLimited to "Try again in 3 min", said(429, "rate_limited", "Retry-After" to "150"))
        assertEquals(Kind.SignedOut, said(403, "no_account").first)
        assertEquals(Kind.Server, said(503, "x").first)
    }

    @Test fun `what can't be right is never sent`() {
        assertEquals("invite_invalid", refused { whoInvites("HR7M-2QX") }.code)
        assertEquals("invite_invalid", refused { askToConnect("../me") }.code)
        for (bad in listOf("", "../../me", "short")) {
            assertEquals("friend_not_found", refused { comparison(bad) }.code)
            assertEquals("friend_not_found", refused { agreeToCompare(bad, card) }.code)
            assertEquals("request_not_found", refused { answer(bad, true) }.code)
        }
        assertEquals(0, server.requestCount)
    }
}
