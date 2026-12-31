package app.keepsky.core.friends

import app.keepsky.core.data.AirlineDirectory
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.FlightNumber
import app.keepsky.core.flight.Settings
import app.keepsky.core.geo.distanceKm
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import app.keepsky.core.travel.ConnectionPlan
import app.keepsky.core.travel.Connections
import kotlinx.serialization.Serializable
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant

// Flights people share with you by link. They have nothing to do with a feed account or a server: the link holds the
// flight, and whoever opens it follows it with their own alerts.

/** How much you want to hear about one person's flights. */
@Serializable
enum class FriendAlerts {
    None, JustLanded, Basics, Everything;

    val label: String
        get() = when (this) {
            None -> tr("None")
            JustLanded -> tr("Just landed")
            Basics -> tr("Basics")
            Everything -> tr("Everything")
        }

    val detail: String
        get() = when (this) {
            None -> tr("No alerts")
            JustLanded -> tr("Only when they land")
            Basics -> tr("Delays, cancellations, takeoff and landing")
            Everything -> tr("Every change, including gates")
        }
}

@Serializable
data class FriendProfile(val name: String, val alerts: FriendAlerts = FriendAlerts.Basics)

fun Settings.friendAlerts(name: String?): FriendAlerts = friends.firstOrNull { it.name == name }?.alerts ?: FriendAlerts.Basics

/** With [name] among the people you follow. */
fun Settings.knowing(name: String?): Settings =
    if (name == null || friends.any { it.name == name }) this else copy(friends = friends + FriendProfile(name))

fun Settings.withFriendAlerts(name: String, level: FriendAlerts): Settings =
    knowing(name).let { s -> s.copy(friends = s.friends.map { if (it.name == name) it.copy(alerts = level) else it }) }

/** Whether this level lets a change through. A small delay of someone else's flight is not worth a sound. */
internal fun FriendAlerts.allows(kind: EventKind, f: Flight): Boolean = when (this) {
    FriendAlerts.None -> false
    FriendAlerts.Everything -> true
    FriendAlerts.JustLanded -> kind == EventKind.Landed || kind == EventKind.Arrived
    FriendAlerts.Basics -> when (kind) {
        EventKind.Departed, EventKind.Takeoff, EventKind.Landed, EventKind.Arrived, EventKind.Cancelled, EventKind.Diverted -> true
        EventKind.Delay -> f.departure.delayMinutes >= 30 || f.arrival.delayMinutes >= 30
        else -> false
    }
}

/**
 * `keepsky://flight?n=VL+12&from=LHR&to=DEL&dep=…&arr=…&by=Sam`: the number, the route, the scheduled times in seconds
 * and your name if you gave one. Never the seat or the booking code. The iPhone app makes and opens the same link.
 */
object FollowLink {
    /** New links are made with the first. "contrail" is the app's old name, and its links still open. */
    val schemes = listOf("keepsky", "contrail")
    private const val MAX_NAME = 40
    private val LONGEST: Duration = Duration.ofHours(22)
    private val anywhere = Regex("(?:keepsky|contrail)://flight\\?[^\\s<>\"]+", RegexOption.IGNORE_CASE)

    fun make(f: Flight, sharedBy: String): String {
        fun part(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
        val by = sharedBy.trim().take(MAX_NAME).ifEmpty { tr("A friend") }
        return "${schemes[0]}://flight?n=${part(f.number)}&from=${part(f.departure.airport.code)}&to=${part(f.arrival.airport.code)}" +
            "&dep=${f.departure.scheduled.epochSecond}&arr=${f.arrival.scheduled.epochSecond}&by=${part(by)}"
    }

    /** The first such link in a message. */
    fun find(text: String): String? = anywhere.find(text)?.value

    /** Anyone can write a link, so every part is checked before it becomes a flight. Null when one doesn't hold. */
    fun read(link: String, airport: (String) -> Airport?): Flight? {
        val (head, query) = link.trim().substringBefore('#').split('?', limit = 2).takeIf { it.size == 2 } ?: return null
        val scheme = head.substringBefore("://").lowercase()
        if (scheme !in schemes || head.substringAfter("://", "").trimEnd('/').lowercase() != "flight") return null
        val parts = HashMap<String, String>()
        for (pair in query.split('&')) {
            val name = pair.substringBefore('=')
            // The iPhone writes a space as %20 and leaves a plus as it is.
            val value = runCatching { URLDecoder.decode(pair.substringAfter('=', "").replace("+", "%2B"), "UTF-8") }.getOrNull() ?: return null
            parts.putIfAbsent(name, value)
        }
        val raw = parts["n"]?.takeIf { it.length <= 12 } ?: return null
        val number = FlightNumber.parse(raw) ?: return null
        val from = parts["from"]?.takeIf { it.length <= 4 }?.let(airport) ?: return null
        val to = parts["to"]?.takeIf { it.length <= 4 }?.let(airport) ?: return null
        val departs = instant(parts["dep"]) ?: return null
        val arrives = instant(parts["arr"]) ?: return null
        val block = Duration.between(departs, arrives)
        if (block <= Duration.ZERO || block >= LONGEST) return null
        return Flight(
            number = FlightNumber.display(raw), airlineName = AirlineDirectory.airline(number.airline)?.name.orEmpty(), airlineIata = number.airline,
            departure = Endpoint(from, departs), arrival = Endpoint(to, arrives),
            // Until a data source has confirmed it, it is only what someone wrote.
            source = FlightSource.Manual, sourceName = tr("Shared link"),
            friendName = name(parts["by"]),
        )
    }

    /** Someone else's text: kept short, on one line and without characters that turn or hide what follows. */
    private fun name(raw: String?): String =
        raw.orEmpty().filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }.replace(Regex("\\s+"), " ").trim().take(MAX_NAME).trim().ifEmpty { tr("A friend") }

    private fun instant(text: String?): Instant? {
        val seconds = text?.toDoubleOrNull()?.takeIf { it.isFinite() && it > -4_102_444_800.0 && it < 4_102_444_800.0 } ?: return null
        return Instant.ofEpochSecond(seconds.toLong())
    }
}

/** Totals for landed flights. */
data class AirTotals(val flights: Int = 0, val km: Double = 0.0, val hours: Double = 0.0, val countries: Set<String> = emptySet())

/** An airport you and your friends pass through often. [topVisitor] is null when that is you. */
data class RunwayRegular(val airport: Airport, val visits: Int, val topVisitor: String?, val topVisitorCount: Int)

/** What can be said from the flights shared with you. Always about those only: a friend's real totals are probably higher. */
object FriendInsights {
    fun totals(flights: List<Flight>, now: Instant): AirTotals {
        val done = flights.filter { it.phase != FlightPhase.Cancelled && it.arrival.best <= now }
        return AirTotals(
            flights = done.size, km = done.sumOf { it.distanceKm },
            hours = done.sumOf { Duration.between(FlightClock.takeoff(it), FlightClock.landing(it)).seconds.coerceAtLeast(0) / 3600.0 },
            countries = done.flatMap { listOf(it.departure.airport.country, it.arrival.airport.country) }.filter { it.isNotEmpty() }.toSet(),
        )
    }

    /** Top airports by visits: a departure and an arrival count once each. */
    fun regulars(mine: List<Flight>, friends: List<Flight>, top: Int = 3): List<RunwayRegular> {
        class Seen(val airport: Airport, val by: MutableMap<String?, Int> = LinkedHashMap())
        val seen = LinkedHashMap<String, Seen>()
        fun visit(a: Airport, who: String?) { seen.getOrPut(a.code) { Seen(a) }.by.merge(who, 1, Int::plus) }
        for (f in mine) if (f.phase != FlightPhase.Cancelled) { visit(f.departure.airport, null); visit(f.arrival.airport, null) }
        for (f in friends) if (f.phase != FlightPhase.Cancelled) { val who = f.friendName ?: tr("Friend"); visit(f.departure.airport, who); visit(f.arrival.airport, who) }
        return seen.values.sortedWith(compareByDescending<Seen> { it.by.values.sum() }.thenBy { it.airport.code }).take(top).map { s ->
            val best = s.by.entries.sortedWith(compareByDescending<Map.Entry<String?, Int>> { it.value }.thenBy { it.key ?: tr("You") }).first()
            RunwayRegular(s.airport, s.by.values.sum(), best.key, best.value)
        }
    }

    /** One person's flights where the next leaves from where the last one landed, up to a day apart. */
    fun connections(flights: List<Flight>, citizenship: String = "", miles: Boolean = false): List<ConnectionPlan> =
        flights.filter { it.phase != FlightPhase.Cancelled }.sortedBy { it.departure.best }.zipWithNext().mapNotNull { (a, b) ->
            val gap = Duration.between(a.arrival.best, b.departure.best)
            if (a.arrival.airport.code != b.departure.airport.code || gap.isNegative || gap >= LONGEST_CHANGE) null else Connections.plan(a, b, citizenship, miles)
        }

    private val LONGEST_CHANGE: Duration = Duration.ofHours(24)
}
