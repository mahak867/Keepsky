package app.keepsky.core.friends

import app.keepsky.core.feed.FeedAuthor
import app.keepsky.core.store.Clock
import java.time.Duration
import java.time.ZoneId

/**
 * Made-up friends for sample mode, previews and screenshots: people of the sample feed, with the server's rules that
 * matter on screen. [people] gives them by id and [follows] is who you follow there, so unfollowing ends it here too.
 */
internal class SampleFriendsApi(
    private val clock: Clock,
    /** The sample feed's own, as both change who is followed. */
    private val lock: Any,
    private val people: (String) -> FeedAuthor?,
    private val follows: MutableSet<String>,
    private val needAccount: () -> Unit,
) : FriendsApi {
    private val theirs = FriendTotals(flights = 62, km = 84_210, hours = 118, countries = 14, airports = 27, longestKm = 7_190)
    private val theirYear = FriendTotals(flights = 23, km = 24_900, hours = 36, countries = 5, airports = 12, longestKm = 5_940)
    private val theirCountries = setOf("India", "Singapore", "Sri Lanka", "United Arab Emirates", "United Kingdom")

    private val comparing = linkedMapOf("sample-ana" to Comparing.On, "sample-mei" to Comparing.Asks, "sample-kenji" to Comparing.Off)
    private val requests = linkedMapOf("sample-sam" to "link")
    private var invite: FriendInvite? = null
    private var mine: CompareCard? = null

    override suspend fun friends(): FriendsList = locked {
        FriendsList(
            friends = comparing.filterKeys { it in follows }.mapNotNull { (id, state) ->
                people(id)?.let { Friend(it.id, it.displayName, it.avatar, state, theirs.takeIf { state == Comparing.On }) }
            },
            requests = requests.mapNotNull { (id, via) -> people(id)?.let { FriendRequest(it.id, it.displayName, it.avatar, via) } },
            invite = invite, mayAsk = true, sharing = sharing,
        )
    }

    private val sharing: Boolean get() = comparing.any { (id, state) -> id in follows && state != Comparing.Off }

    override suspend fun newInvite(): FriendInvite = locked {
        FriendInvite("HR7M-2QXK", clock.now().plus(Duration.ofDays(7)).toEpochMilli().toDouble(), "https://keepsky.mahakf.xyz/f/HR7M2QXK").also { invite = it }
    }

    override suspend fun whoInvites(code: String): InvitePerson = locked {
        when (FriendRules.readCode(code)) {
            null, "22222222" -> throw FriendProblems.refusal(FriendProblems.BAD_CODE)
            "HR7M2QXK" -> throw FriendProblems.refusal("own_invite")
            else -> InvitePerson(checkNotNull(people("sample-priya")), friends = false)
        }
    }

    override suspend fun askToConnect(code: String): Boolean = locked { false }

    override suspend fun answer(id: String, yes: Boolean) = locked {
        if (requests.remove(id) == null && yes) throw FriendProblems.refusal(FriendProblems.NO_REQUEST)
        if (yes) {
            follows += id
            comparing[id] = Comparing.Off
        }
    }

    override suspend fun sendTotals(card: CompareCard) = locked { mine = card }

    override suspend fun comparison(id: String): FriendComparison = locked {
        val friend = people(id)?.takeIf { id in follows && comparing[id] == Comparing.On } ?: throw FriendProblems.refusal(FriendProblems.NOT_COMPARING)
        val me = mine ?: FriendRules.card(emptyList(), clock.now())
        FriendComparison(
            friend, clock.now().atZone(ZoneId.systemDefault()).year,
            me = FriendComparison.Side(me.all, me.year.totals), them = FriendComparison.Side(theirs, theirYear), bothBeenTo = me.countries.filter { it in theirCountries },
        )
    }

    override suspend fun agreeToCompare(id: String, card: CompareCard): Comparing = locked {
        if (id !in follows || id !in comparing) throw FriendProblems.refusal(FriendProblems.GONE)
        mine = card
        val now = if (comparing[id] == Comparing.Off) Comparing.Asked else if (comparing[id] == Comparing.Asks) Comparing.On else comparing.getValue(id)
        now.also { comparing[id] = it }
    }

    override suspend fun stopComparing(id: String) = locked {
        if (id in comparing) comparing[id] = Comparing.Off
        if (!sharing) mine = null
    }

    private inline fun <T> locked(block: () -> T): T = synchronized(lock) {
        needAccount()
        block()
    }
}
