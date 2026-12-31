package app.keepsky.core.friends

import app.keepsky.core.feed.FeedException
import app.keepsky.core.feed.FeedProblem
import app.keepsky.core.feed.Outcome
import kotlinx.coroutines.flow.StateFlow

data class FriendsState(
    /** Null until the server, or the list kept from last time, said who they are. */
    val list: FriendsList? = null,
    val loading: Boolean = false,
    /** [list] is the one kept from last time, not yet confirmed. */
    val stale: Boolean = false,
    /** Why the list couldn't be loaded. The one from before stays on show. */
    val problem: FeedProblem? = null,
) {
    fun friend(id: String): Friend? = list?.friends?.firstOrNull { it.id == id }
}

/** Everything the friends screens read and do. `FriendsStore` is the real one, on the server or on made-up friends. */
interface FriendsModel {
    val state: StateFlow<FriendsState>

    fun refresh()

    suspend fun makeInvite(): Outcome
    suspend fun whoInvites(code: String): Result<InvitePerson>
    /** True when you are connected at once, because they had asked you too. */
    suspend fun askToConnect(code: String): Result<Boolean>
    suspend fun answer(id: String, yes: Boolean): Outcome
    /** Ends the friendship: you stop following them, and a comparison goes with it. */
    suspend fun remove(id: String): Outcome

    suspend fun comparison(id: String): Result<FriendComparison>
    /** Asks a friend to compare, or says yes to one who asked. This is the only way the first totals leave the phone. */
    suspend fun agree(id: String): Result<Comparing>
    /** Says no, takes the question back, or stops. */
    suspend fun stop(id: String): Outcome
    /** What a yes would send. */
    suspend fun myCard(): CompareCard
}

/** True when the server said no because only Premium starts a comparison. */
val Throwable.needsPremium: Boolean get() = this is FeedException && code == FriendProblems.PREMIUM
