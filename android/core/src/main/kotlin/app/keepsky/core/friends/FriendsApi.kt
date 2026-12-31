package app.keepsky.core.friends

import app.keepsky.core.feed.FeedException
import app.keepsky.core.feed.FeedProblem
import app.keepsky.core.feed.FeedProblem.Kind
import app.keepsky.core.feed.HttpFeedApi
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.KeepskyJson
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

/**
 * Friends on the server the feed is on, with the feed's own key and account. [HttpFriendsApi] is a Keepsky server,
 * [SampleFriendsApi] made-up people. A call that fails throws [FeedException] and nothing else.
 */
interface FriendsApi {
    suspend fun friends(): FriendsList
    /** A new code. The one before stops working. */
    suspend fun newInvite(): FriendInvite
    suspend fun whoInvites(code: String): InvitePerson
    /** True when that made you friends right away, because they had asked you too. */
    suspend fun askToConnect(code: String): Boolean
    suspend fun answer(id: String, yes: Boolean)
    /** New totals after a flight, only for someone who compares. */
    suspend fun sendTotals(card: CompareCard)
    suspend fun comparison(id: String): FriendComparison
    /** Asks a friend to compare, or says yes to one who asked. */
    suspend fun agreeToCompare(id: String, card: CompareCard): Comparing
    /** Says no, takes the question back, or stops. */
    suspend fun stopComparing(id: String)
}

/** What the friends routes' own refusals mean, in words. Everything else keeps the feed's. */
internal object FriendProblems {
    const val PREMIUM = "premium_needed"
    const val GONE = "friend_not_found"
    const val NOT_COMPARING = "not_comparing"
    const val NO_REQUEST = "request_not_found"
    const val BAD_CODE = "invite_invalid"
    const val NO_ROUTE = "not_found"

    fun refusal(code: String) = FeedException(requireNotNull(own(code)), code)

    private fun own(code: String?): FeedProblem? = when (code) {
        BAD_CODE -> refused(tr("That code doesn't work any more. Ask your friend for a new one."))
        "own_invite" -> refused(tr("That's your own code. Send it to a friend."))
        NO_REQUEST -> refused(tr("They took that back."))
        GONE -> refused(tr("You two aren't connected any more."))
        NOT_COMPARING -> refused(tr("You two aren't comparing any more."))
        PREMIUM -> refused(tr("Starting a comparison is part of Keepsky Premium."))
        // It comes as a 429, but it is their list that is full, and nothing here has to wait.
        "too_many_requests_waiting" -> refused(tr("Too many people are waiting for them right now. Try again later."))
        NO_ROUTE -> refused(tr("Your Keepsky server can't connect friends yet. Update it to the latest version."))
        else -> null
    }

    fun of(e: FeedException): FeedException {
        val problem = own(e.code) ?: (if (e.problem.kind == Kind.NotFound) own(NO_ROUTE) else null) ?: return e
        return FeedException(problem, e.code ?: NO_ROUTE)
    }

    private fun refused(message: String) = FeedProblem(Kind.Refused, message)
}

/** The routes in backend/src/friends.ts, sent the way every feed request is: same key, same server, same patience. */
internal class HttpFriendsApi(private val feed: HttpFeedApi) : FriendsApi {
    @Serializable private data class InviteAnswer(val invite: FriendInvite)
    @Serializable private data class Asked(val state: String)
    @Serializable private data class State(val comparing: Comparing)

    override suspend fun friends(): FriendsList = ask("GET", "", FriendsList.serializer())
    override suspend fun newInvite(): FriendInvite = ask("POST", "/invite", InviteAnswer.serializer()).invite

    // A code that can't be one isn't sent, so no try is used up on it.
    private fun clean(code: String): String = FriendRules.readCode(code) ?: throw FriendProblems.refusal(FriendProblems.BAD_CODE)
    private fun clean(id: String, orElse: String): String = if (ID.matches(id)) id else throw FriendProblems.refusal(orElse)

    override suspend fun whoInvites(code: String): InvitePerson = ask("GET", "/invites/${clean(code)}", InvitePerson.serializer())

    override suspend fun askToConnect(code: String): Boolean {
        val clean = clean(code)
        return ask("POST", "/requests", Asked.serializer()) {
            put("code", clean)
            put("via", "code")
        }.state == "friends"
    }

    override suspend fun answer(id: String, yes: Boolean) {
        ask(if (yes) "PUT" else "DELETE", "/requests/${clean(id, FriendProblems.NO_REQUEST)}", JsonObject.serializer())
    }

    override suspend fun sendTotals(card: CompareCard) {
        ask("PUT", "/card", JsonObject.serializer()) { put("card", KeepskyJson.encodeToJsonElement(card)) }
    }

    override suspend fun comparison(id: String): FriendComparison =
        ask("GET", "/${clean(id, FriendProblems.GONE)}/compare", FriendComparison.serializer())

    override suspend fun agreeToCompare(id: String, card: CompareCard): Comparing =
        ask("PUT", "/${clean(id, FriendProblems.GONE)}/compare", State.serializer()) { put("card", KeepskyJson.encodeToJsonElement(card)) }.comparing

    override suspend fun stopComparing(id: String) {
        ask("DELETE", "/${clean(id, FriendProblems.GONE)}/compare", JsonObject.serializer())
    }

    private suspend fun <T> ask(method: String, path: String, type: KSerializer<T>, body: (JsonObjectBuilder.() -> Unit)? = null): T = try {
        feed.ask(method, "social/friends$path", type, body)
    } catch (e: FeedException) {
        throw FriendProblems.of(e)
    }

    private companion object {
        /** An account id, before it goes into an address. */
        val ID = Regex("[A-Za-z0-9_-]{16,64}")
    }
}
