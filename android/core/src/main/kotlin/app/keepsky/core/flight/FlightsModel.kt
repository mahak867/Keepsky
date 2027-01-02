package app.keepsky.core.flight

import app.keepsky.core.friends.FriendProfile
import app.keepsky.core.model.Airport
import app.keepsky.core.model.AlertLevel
import app.keepsky.core.model.Flight
import app.keepsky.core.model.TravelReason
import app.keepsky.core.travel.AirportRoutine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

/** Settings kept on the device. */
@Serializable
data class Settings(
    val useMiles: Boolean = false,
    /** 12 or 24 hours whatever the phone uses; null goes with the phone. */
    val clock24: Boolean? = null,
    /** The hint about holding a flight was read. */
    val knowsHold: Boolean = false,
    val alertsOn: Boolean = true,
    val boardingReminder: Boolean = true,
    val checkInReminder: Boolean = true,
    val earlyWarnings: Boolean = true,
    /** What the day holds, on the morning of a flight. */
    val morningSummary: Boolean = true,
    val feedAlerts: Boolean = true,
    /** The countdown on the lock screen, for every flight you haven't chosen something else for. */
    val countdown: Boolean = true,
    /** "system", "light" or "dark". */
    val appearance: String = "dark",
    /** "satellite", or "standard" for the globe drawn from its coastlines. */
    val mapStyle: String = "satellite",
    val sampleTrips: Boolean = false,
    val onboarded: Boolean = false,
    /** Overrides the address built into the app; empty uses the built-in one. */
    val serverUrl: String = "",
    /** The country whose passport you hold, only to time passport control on a connection. */
    val citizenship: String = "",
    /** Minutes you want at the airport before departure, for a flight within a country and across a border. */
    val bufferDomestic: Int = 90,
    val bufferInternational: Int = 150,
    /** Minutes it takes you to each airport, as you typed them, by the airport's code. */
    val travelMinutes: Map<String, Int> = emptyMap(),
    /** Where you stay, as typed for the taxi, by flight. Never leaves the phone. */
    val addresses: Map<String, String> = emptyMap(),
    val trips: TripEdits = TripEdits(),
    /** Airports you starred, by code, in the order you did. */
    val airports: List<String> = emptyList(),
    /** When each flight's wake-up alarm is set to ring, by flight. */
    val wakes: Map<String, Long> = emptyMap(),
    /** Minutes you need between waking up and leaving. */
    val getReady: Int = 60,
    val leaveReminder: Boolean = true,
    /** Your own steps at the airport take the place of the two buffers. */
    val useRoutine: Boolean = false,
    val routine: AirportRoutine = AirportRoutine(),
    /** When badges were first looked at on this phone, and the levels that have been shown since or were there already. */
    val badgesSince: Long? = null,
    val badgesSeen: Set<String> = emptySet(),
    /** Flights whose print has drawn itself. It does that once. */
    val printsSeen: Set<String> = emptySet(),
    /** Your name on the flights you share by link. Empty says "A friend". */
    val displayName: String = "",
    val alertFriends: Boolean = true,
    /** People whose flights you follow. The order here is the order on screen. */
    val friends: List<FriendProfile> = emptyList(),
)

/** Where flight data comes from right now, in words for the screen. */
data class SourceStatus(val name: String, val isSample: Boolean, val canLookUp: Boolean)

/** [until] is when a limit ends, where the server says. */
data class FlightProblem(val kind: Kind, val message: String, val until: Instant? = null) {
    /** Off: Keepsky's server has no flight lookups, or this app has no server. */
    enum class Kind { Offline, Off, OverLimit, NotFound, Server }
}

data class FlightsState(
    val loaded: Boolean = false,
    /** Yours, sorted by departure. Includes sample trips while they are on, each with `isSample`. */
    val flights: List<Flight> = emptyList(),
    /** Flights others shared with you, sorted by departure. Apart from yours, so nothing that counts yours can count them. */
    val friendFlights: List<Flight> = emptyList(),
    val refreshing: Boolean = false,
    /** How new the newest answer about one of your flights is. The source was asked then, which can be before this phone asked. */
    val lastRefresh: Instant? = null,
    val problem: FlightProblem? = null,
    val online: Boolean = true,
    val source: SourceStatus = SourceStatus("", isSample = false, canLookUp = false),
    val settings: Settings = Settings(),
) {
    /** One flight, yours or a friend's. */
    fun find(id: String): Flight? = flights.firstOrNull { it.id == id } ?: friendFlights.firstOrNull { it.id == id }
}

/** What you type for a flight no source can look up. Times are local to each airport. */
data class ManualFlight(
    val number: String,
    val airline: String,
    val from: Airport,
    val to: Airport,
    val departure: java.time.LocalDateTime,
    val arrival: java.time.LocalDateTime,
)

/** What you put right on a flight. Times are local to each airport; null leaves them, and whether it is cancelled, as they are. */
data class FlightEdit(
    val departure: java.time.LocalDateTime? = null,
    val arrival: java.time.LocalDateTime? = null,
    val cancelled: Boolean? = null,
    val departureTerminal: String? = null,
    val departureGate: String? = null,
    val arrivalTerminal: String? = null,
    val baggageBelt: String? = null,
    val cabin: String? = null,
)

sealed interface LookupResult {
    /** More than one when the number flies several legs that day. */
    data class Found(val flights: List<Flight>) : LookupResult
    data class Failed(val problem: FlightProblem) : LookupResult
}

sealed interface BoardAnswer {
    data class Found(val rows: List<BoardRow>) : BoardAnswer
    data class Failed(val problem: FlightProblem) : BoardAnswer
}

/** Everything the flight screens read and do. `FlightStore` is the real one. */
interface FlightsModel {
    val state: StateFlow<FlightsState>

    fun refresh()
    suspend fun refreshOne(id: String)
    suspend fun lookUp(number: String, day: LocalDate): LookupResult
    /** Keeps [flight], or adds what it knows to the same flight already in the list. Gives the id it is kept under. */
    fun add(flight: Flight): String
    /** Other nonstop flights to the same place soon. Costs one request on the reader's key, so only when they ask. */
    suspend fun alternates(id: String): AlternateFlights.Answer
    /** What leaves [airport] in the next hours. Costs one lookup, so only when they ask. */
    suspend fun board(airport: Airport): BoardAnswer
    /** Adds the ones that aren't in the list yet, and leaves the others as they are. Gives how many were new. */
    fun addAll(flights: List<Flight>): Int
    fun addManual(input: ManualFlight): FlightProblem?
    fun remove(id: String)
    /** Forgets someone whose flights you follow, and removes the flights they shared. */
    fun removeFriend(name: String)
    fun restore(flight: Flight)
    /** Puts [edit] in place, or says why not. */
    fun edit(id: String, edit: FlightEdit): FlightProblem?
    fun setDetails(id: String, seat: String?, bookingCode: String?, notes: String?)
    fun setAlerts(id: String, level: AlertLevel)
    fun setReason(id: String, reason: TravelReason)
    /** Shows or hides this flight's countdown whatever the setting says; null follows the setting again. */
    fun setCountdown(id: String, on: Boolean?)
    fun searchAirports(query: String, limit: Int = 8): List<Airport>
    fun airport(code: String): Airport?

    fun updateSettings(change: (Settings) -> Settings)
}
