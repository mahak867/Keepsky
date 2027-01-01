package app.keepsky.core.friends

import app.keepsky.core.feed.FeedAuthor
import app.keepsky.core.feed.FeedImage
import app.keepsky.core.feed.FeedServer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant

// Friends with a feed account: people who follow each other. Two of them can compare how much they've flown, once both
// said yes (backend/src/friends.ts). Flights never go to the server for this: each person's own phone works out a few
// totals and sends those, and a "no" from either side deletes them there.

/** A person's totals, worked out on their own device from their saved flights. */
@Serializable
data class FriendTotals(val flights: Int, val km: Int, val hours: Int, val countries: Int, val airports: Int, val longestKm: Int)

/** What a device sends once its person said yes to comparing. Nothing about any one flight has a place in it. */
@Serializable
data class CompareCard(
    val all: FriendTotals,
    val year: Year,
    /** Names of countries flown to. A friend only ever sees the ones on both lists. */
    val countries: List<String>,
) {
    @Serializable
    data class Year(val year: Int, val flights: Int, val km: Int, val hours: Int, val countries: Int, val airports: Int, val longestKm: Int) {
        constructor(year: Int, t: FriendTotals) : this(year, t.flights, t.km, t.hours, t.countries, t.airports, t.longestKm)

        val totals: FriendTotals get() = FriendTotals(flights, km, hours, countries, airports, longestKm)
    }
}

@Serializable
data class FriendInvite(
    /** As people see it, "HR7M-2QXK". */
    val code: String,
    /** Milliseconds since 1970, by the server's clock. */
    val expiresAt: Double,
    /** The web address that opens the invite, when the server knows where its web app is. */
    val url: String? = null,
) {
    val expires: Instant get() = Instant.ofEpochMilli(expiresAt.toLong())
    /** [url] when it is an ordinary secure web address, which is the only kind worth sending to anyone. */
    val link: String? get() = url?.takeIf { it.startsWith("https://", ignoreCase = true) && FeedServer.clean(it) != null }
}

@Serializable
enum class Comparing {
    /** Both said yes. */
    @SerialName("on") On,
    /** Waiting for them. */
    @SerialName("asked") Asked,
    /** They are waiting for you. */
    @SerialName("asks") Asks,
    /** Nobody has asked. */
    @SerialName("off") Off,
}

@Serializable
data class Friend(
    val id: String,
    val displayName: String,
    val avatar: FeedImage? = null,
    val comparing: Comparing = Comparing.Off,
    /** Theirs, once both said yes. */
    val totals: FriendTotals? = null,
) {
    val author: FeedAuthor get() = FeedAuthor(id, displayName, avatar)
    val firstName: String get() = FriendRules.firstName(displayName)
}

/** Someone who opened your link or typed your code, and waits for your yes. */
@Serializable
data class FriendRequest(
    val id: String,
    val displayName: String,
    val avatar: FeedImage? = null,
    /** "link" or "code". */
    val via: String = "code",
) {
    val author: FeedAuthor get() = FeedAuthor(id, displayName, avatar)
    val firstName: String get() = FriendRules.firstName(displayName)
}

@Serializable
data class FriendsList(
    val friends: List<Friend> = emptyList(),
    val requests: List<FriendRequest> = emptyList(),
    val invite: FriendInvite? = null,
    /** Starting a comparison is part of Premium. Answering one never is. */
    val mayAsk: Boolean = false,
    /** This account compares with someone, so its totals are kept up to date. */
    val sharing: Boolean = false,
)

/** Whose code it is, before asking them. */
@Serializable
data class InvitePerson(
    val person: FeedAuthor,
    /** They're a friend already. */
    val friends: Boolean = false,
)

@Serializable
data class FriendComparison(val friend: FeedAuthor, val year: Int, val me: Side, val them: Side, val bothBeenTo: List<String> = emptyList()) {
    @Serializable
    data class Side(
        val all: FriendTotals,
        /** Null for someone who hasn't opened Keepsky since New Year. */
        val year: FriendTotals? = null,
    )
}
