package app.keepsky.core.travel

import app.keepsky.core.flight.Fmt
import app.keepsky.core.flight.Settings
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Your own steps between the kerb and the gate, in minutes. */
@Serializable
data class AirportRoutine(val parking: Int = 10, val bagDrop: Int = 15, val security: Int = 25, val lounge: Int = 0, val walkToGate: Int = 10) {
    val total: Int get() = parking + bagDrop + security + lounge + walkToGate
}

data class LeavePlan(
    val leaveAt: Instant,
    /** How long it takes you to get there, as you typed it. */
    val travelMinutes: Int,
    /** At the airport, before departure. */
    val bufferMinutes: Int,
)

/** When to set off for the airport. The app knows no traffic and never asks where you are, so the way there is yours to say. */
object WhenToLeave {
    val travelRange = 1..600

    fun isInternational(f: Flight): Boolean = f.departure.airport.country != f.arrival.airport.country

    fun bufferMinutes(f: Flight, s: Settings): Int =
        if (s.useRoutine) s.routine.total else if (isInternational(f)) s.bufferInternational else s.bufferDomestic

    /** Null until you have said how long you need to this airport. */
    fun plan(f: Flight, s: Settings): LeavePlan? {
        val travel = s.travelMinutes[f.departure.airport.code]?.takeIf { it in travelRange } ?: return null
        val buffer = bufferMinutes(f, s)
        return LeavePlan(f.departure.best - Duration.ofMinutes((buffer + travel).toLong()), travel, buffer)
    }

    /** "45", "45 min", "1:30", "1h 30": null for anything that isn't a time to the airport. */
    fun minutes(typed: String): Int? {
        val parts = Regex("\\d+").findAll(typed).map { it.value.take(4).toInt() }.toList()
        val hours = Regex("\\d\\s*(:|h)", RegexOption.IGNORE_CASE).containsMatchIn(typed)
        val total = when {
            parts.isEmpty() || parts.size > 2 || parts.size == 2 && !hours -> return null
            hours -> parts[0] * 60 + (parts.getOrNull(1)?.also { if (it > 59) return null } ?: 0)
            else -> parts[0]
        }
        return total.takeIf { it in travelRange }
    }

    /** You set off from near the airport, so this is its clock, named when it isn't the phone's. */
    fun leaveTime(at: Instant, f: Flight, device: ZoneId = ZoneId.systemDefault()): String =
        Fmt.timeNamingZone(at, f.departure.airport.zone, f.departure.airport.city, device)

    fun sentence(plan: LeavePlan): String =
        tr("%@ to get there, as you typed it, then %@ at the airport before departure.", Fmt.minutes(plan.travelMinutes), Fmt.minutes(plan.bufferMinutes))

    /** Weekdays from 7 to 10 and from 16 to 19 on the clock where you set off. */
    fun isRushHour(at: Instant, zone: ZoneId): Boolean {
        val local = at.atZone(zone)
        return local.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) && (local.hour in 7..9 || local.hour in 16..18)
    }
}
