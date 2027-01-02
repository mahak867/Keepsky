package app.keepsky.ui.nav

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import java.net.URLDecoder
import java.net.URLEncoder

enum class Tab { Flights, Feed, Sky, Passport }

/** A screen on top of a tab. Each one is a line of text, so the stack survives the app being closed by the system. */
sealed class Screen(val key: String) {
    data class FlightDetail(val id: String) : Screen("flight/$id")
    data class EditFlight(val id: String) : Screen("edit/$id")
    /** The flights that go together with this one. */
    data class Trip(val flightId: String) : Screen("trip/$flightId")
    data object AddFlight : Screen("add")
    /** Reads what is in the import inbox, or asks for text. */
    data object ImportFlights : Screen("import")
    data class Post(val id: String) : Screen("post/$id")
    /** [flightId] fills the flight in, when the post starts from one. */
    data class NewPost(val flightId: String? = null) : Screen("compose/${flightId.orEmpty()}")
    /** "me" is your own. */
    data class Profile(val id: String) : Screen("profile/$id")
    data class People(val id: String, val followers: Boolean) : Screen("people/$id/$followers")
    data object EditProfile : Screen("edit-profile")
    data object Activity : Screen("activity")
    data object Airports : Screen("airports")
    /** What is near your gates on this flight. */
    data class Guide(val id: String) : Screen("guide/$id")
    data class AirportPage(val code: String) : Screen("airport/$code")
    data object Settings : Screen("settings")
    data object FlightData : Screen("settings/data")
    data object Alerts : Screen("settings/alerts")
    data object TripPlanning : Screen("settings/trip")
    data object FeedAccount : Screen("settings/feed")
    data object Devices : Screen("settings/devices")
    data object Blocked : Screen("settings/blocked")
    data object About : Screen("settings/about")
    data object Privacy : Screen("settings/privacy")
    data object Server : Screen("settings/server")
    data object Premium : Screen("premium")
    data object Stats : Screen("stats")
    /** All of them, or one [family] with its levels. */
    data class Badges(val family: String? = null) : Screen("badges/${family.orEmpty()}")
    data object FlightSearch : Screen("search")
    /** The keepsakes: a flight's pass, a flight's print, all prints, a year's story, and a year's card (null is all time). */
    data class Pass(val id: String) : Screen("pass/$id")
    data class PrintOf(val id: String) : Screen("print/$id")
    data object Prints : Screen("prints")
    data class YearReview(val year: Int) : Screen("year/$year")
    data class YearCard(val year: Int?) : Screen("year-card/${year ?: ""}")
    data class Sticker(val year: Int?) : Screen("sticker/${year ?: ""}")
    /** The flight's page in the browser, for others. */
    data class Live(val id: String) : Screen("live/$id")
    /** A flight that came as a link, before it is followed. */
    data class Follow(val link: String) : Screen("follow/${word(link)}")
    /** Flights others share by link, and one of those people. */
    data object FriendFlights : Screen("shared")
    data class Person(val name: String) : Screen("shared/${word(name)}")
    data object Sync : Screen("settings/sync")
    data object Friends : Screen("friends")
    data object Connect : Screen("friends/connect")
    data class Friend(val id: String) : Screen("friends/one/$id")
    /** What comparing shares, before saying yes to it. */
    data class Agree(val id: String) : Screen("friends/agree/$id")
    data class Compare(val id: String) : Screen("friends/compare/$id")

    companion object {
        /** Someone else's text as one part of a key. */
        private fun word(text: String): String = URLEncoder.encode(text, "UTF-8")
        private fun text(word: String): String? = runCatching { URLDecoder.decode(word, "UTF-8") }.getOrNull()

        fun parse(key: String): Screen? {
            val p = key.split('/')
            return when (p[0]) {
                "flight" -> FlightDetail(p.getOrNull(1) ?: return null)
                "edit" -> EditFlight(p.getOrNull(1) ?: return null)
                "trip" -> Trip(p.getOrNull(1) ?: return null)
                "add" -> AddFlight
                "airports" -> Airports
                "guide" -> Guide(p.getOrNull(1) ?: return null)
                "airport" -> AirportPage(p.getOrNull(1) ?: return null)
                "import" -> ImportFlights
                "post" -> Post(p.getOrNull(1) ?: return null)
                "compose" -> NewPost(p.getOrNull(1)?.ifEmpty { null })
                "profile" -> Profile(p.getOrNull(1) ?: return null)
                "people" -> People(p.getOrNull(1) ?: return null, p.getOrNull(2) == "true")
                "edit-profile" -> EditProfile
                "activity" -> Activity
                "settings" -> when (p.getOrNull(1)) {
                    null -> Settings
                    "data" -> FlightData
                    "alerts" -> Alerts
                    "trip" -> TripPlanning
                    "feed" -> FeedAccount
                    "devices" -> Devices
                    "blocked" -> Blocked
                    "about" -> About
                    "privacy" -> Privacy
                    "server" -> Server
                    "sync" -> Sync
                    else -> null
                }
                "premium" -> Premium
                "stats" -> Stats
                "badges" -> Badges(p.getOrNull(1)?.ifEmpty { null })
                "search" -> FlightSearch
                "pass" -> Pass(p.getOrNull(1) ?: return null)
                "print" -> PrintOf(p.getOrNull(1) ?: return null)
                "prints" -> Prints
                "year" -> YearReview(p.getOrNull(1)?.toIntOrNull() ?: return null)
                "year-card" -> YearCard(p.getOrNull(1)?.toIntOrNull())
                "sticker" -> Sticker(p.getOrNull(1)?.toIntOrNull())
                "live" -> Live(p.getOrNull(1) ?: return null)
                "follow" -> Follow(text(p.getOrNull(1) ?: return null) ?: return null)
                "shared" -> if (p.size < 2) FriendFlights else Person(text(p[1]) ?: return null)
                "friends" -> when (p.getOrNull(1)) {
                    null -> Friends
                    "connect" -> Connect
                    "one" -> Friend(p.getOrNull(2) ?: return null)
                    "agree" -> Agree(p.getOrNull(2) ?: return null)
                    "compare" -> Compare(p.getOrNull(2) ?: return null)
                    else -> null
                }
                else -> null
            }
        }
    }
}

/** Where the reader is: a tab, and the screens opened on top of it. */
class Navigator(tab: Tab = Tab.Flights, screens: List<Screen> = emptyList()) {
    var tab by mutableStateOf(tab)
        private set
    private val stack = mutableStateListOf<Screen>().apply { addAll(screens) }
    val screens: List<Screen> get() = stack
    val top: Screen? get() = stack.lastOrNull()
    /** Back leaves a screen, then a tab for Flights, then the app. */
    val canGoBack: Boolean get() = stack.isNotEmpty() || tab != Tab.Flights
    /** Which way the last move went, for the transition. */
    var forward by mutableStateOf(true)
        private set

    fun open(screen: Screen) {
        if (stack.lastOrNull() == screen) return
        forward = true
        stack.add(screen)
    }

    /** Takes the place of the open screen, so Back doesn't return to a finished form. */
    fun replace(screen: Screen) {
        forward = true
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        stack.add(screen)
    }

    fun back(): Boolean {
        forward = false
        if (stack.isNotEmpty()) { stack.removeAt(stack.lastIndex); return true }
        if (tab != Tab.Flights) { tab = Tab.Flights; return true }
        return false
    }

    fun select(next: Tab) {
        forward = true
        stack.clear()
        tab = next
    }

    companion object {
        val Saver = Saver<Navigator, List<String>>(
            save = { n -> listOf(n.tab.name) + n.stack.map { it.key } },
            restore = { saved ->
                Navigator(Tab.entries.firstOrNull { it.name == saved.firstOrNull() } ?: Tab.Flights, saved.drop(1).mapNotNull(Screen::parse))
            },
        )
    }
}
