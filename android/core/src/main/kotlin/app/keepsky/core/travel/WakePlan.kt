package app.keepsky.core.travel

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Settings
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.KeepskyJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.time.Duration
import java.time.Instant

/** One alarm as the phone has it, with all that it says, so that it can be set again when nothing else can be read. */
@Serializable
data class PendingWake(val at: Long, val rang: Boolean, val title: String, val body: String) {
    companion object {
        private val all = MapSerializer(String.serializer(), serializer())
        fun write(wakes: Map<String, PendingWake>): String = KeepskyJson.encodeToString(all, wakes)
        fun read(text: String?): Map<String, PendingWake> = text?.let { runCatching { KeepskyJson.decodeFromString(all, it) }.getOrNull() }.orEmpty()
    }
}

/** The wake-up alarm for an early flight: when to offer one, when it rings, and where it goes when the flight moves. */
object WakePlan {
    private const val EARLY_DEPARTURE = 9
    private const val EARLY_LEAVE = 7
    /** The way to the airport, until you have said how long yours is. */
    const val ASSUMED_TRAVEL = 45
    /** A smaller change leaves the alarm where it is. */
    private val WORTH_MOVING: Duration = Duration.ofMinutes(15)
    private val AHEAD: Duration = Duration.ofDays(14)
    val readyChoices = listOf(30, 45, 60, 90)

    data class Moved(val flight: Flight, val from: Instant, val to: Instant)
    data class Settled(val wakes: Map<String, Long>, val moved: List<Moved>)

    fun leaveAt(f: Flight, s: Settings): Instant =
        WhenToLeave.plan(f, s)?.leaveAt ?: (f.departure.best - Duration.ofMinutes((WhenToLeave.bufferMinutes(f, s) + ASSUMED_TRAVEL).toLong()))

    fun wakeAt(f: Flight, s: Settings): Instant = leaveAt(f, s) - Duration.ofMinutes(s.getReady.toLong())

    /** When it would ring, for your own early flights in the next two weeks. Null when there is nothing to offer. */
    fun offer(f: Flight, s: Settings, now: Instant): Instant? {
        if (over(f, now) || f.departure.best > now + AHEAD) return null
        val zone = f.departure.airport.zone
        val leave = leaveAt(f, s)
        val early = f.departure.best.atZone(zone).hour < EARLY_DEPARTURE || leave.atZone(zone).hour < EARLY_LEAVE
        return wakeAt(f, s).takeIf { early && it > now }
    }

    /**
     * Where every alarm belongs now. One for a flight that is gone, cancelled or on its way is taken off, one that has rung
     * stays as it is until then, and the rest move with the flight. None ever moves into the past: it rings in a minute instead.
     */
    fun settle(flights: List<Flight>, s: Settings, now: Instant): Settled {
        val moved = mutableListOf<Moved>()
        val wakes = s.wakes.mapNotNull { (id, set) ->
            val f = flights.firstOrNull { it.id == id }?.takeUnless { over(it, now) } ?: return@mapNotNull null
            val old = Instant.ofEpochMilli(set)
            val target = maxOf(wakeAt(f, s), now + Duration.ofMinutes(1))
            if (old <= now || Duration.between(old, target).abs() < WORTH_MOVING) return@mapNotNull id to set
            moved += Moved(f, old, target)
            id to target.toEpochMilli()
        }.toMap()
        return Settled(wakes, moved)
    }

    private fun over(f: Flight, now: Instant): Boolean =
        f.friendName != null || FlightClock.phase(f, now).let { it == FlightPhase.Cancelled || it == FlightPhase.Diverted || it.hasDeparted } || f.departure.best <= now
}
