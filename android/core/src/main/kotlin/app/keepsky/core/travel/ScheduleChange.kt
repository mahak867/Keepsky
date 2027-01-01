package app.keepsky.core.travel

import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The airline moved the flight well ahead of the day: weeks before, often without telling anyone. That is no delay, and
 * other rules apply to it. Measured from the schedule first saved for the flight.
 *
 * Rules as the regulators' own pages had them in December 2026 (the iPhone app's ScheduleWatch.swift has the same):
 * - US DOT: a departure 3 h (domestic) or 6 h (international) earlier, or an arrival as much later, is a significant
 *   change, and the fare is refunded to whoever decides not to fly.
 * - EU261: a departure brought forward by more than an hour counts as a cancellation. No compensation with 14 days'
 *   notice; with 7 to 14, none if it leaves up to 2 h earlier and arrives less than 4 h later; under 7 days 1 h and 2 h.
 */
data class ScheduleChange(val departure: Int, val arrival: Int, val noticed: Instant, val noticeDays: Int) {
    val headline: String
        get() {
            val minutes = if (abs(departure) >= SMALLEST) departure else arrival
            val span = Fmt.duration(Duration.ofMinutes(abs(minutes).toLong()))
            return if (minutes == departure) (if (minutes > 0) tr("Departs %@ later than booked", span) else tr("Departs %@ earlier than booked", span))
            else if (minutes > 0) tr("Arrives %@ later than booked", span) else tr("Arrives %@ earlier than booked", span)
        }

    /** What the rules that cover the trip may offer. Empty when none says anything. */
    fun rights(f: Flight): List<PassengerRights.Finding> = listOfNotNull(us(f), eu(f))

    private fun us(f: Flight): PassengerRights.Finding? {
        val from = f.departure.airport.country in PassengerRights.usCountries
        val to = f.arrival.airport.country in PassengerRights.usCountries
        if (!from && !to) return null
        val hours = if (from && to) 3 else 6
        val why = listOfNotNull(
            tr("It now departs %@ hours or more earlier than booked.", hours).takeIf { departure <= -hours * 60 },
            tr("It now arrives %@ hours or more later than booked.", hours).takeIf { arrival >= hours * 60 },
        )
        return if (why.isEmpty()) PassengerRights.Finding(PassengerRights.Regime.UsDot, tr("A refund is up to the airline"), listOf(tr("Below the US significant-change line of %@ hours on this trip, so a refund is up to the airline.", hours)))
        else PassengerRights.Finding(PassengerRights.Regime.UsDot, tr("You may get a full refund"), listOf(tr("This may be a significant change: you may get a full refund if you decide not to fly.")) + why)
    }

    private fun eu(f: Flight): PassengerRights.Finding? {
        if (departure >= -60) return null
        val full = PassengerRights.euAmount(PassengerRights.situation(f)) ?: return null
        val (early, late) = if (noticeDays >= 7) 120 to 240 else 60 to 120
        val close = departure >= -early && arrival < late
        val items = listOf(
            tr("A departure brought forward by more than 1 hour counts as a cancellation under EU rules."), tr("You may choose a refund or another flight."),
            when {
                noticeDays >= 14 -> tr("Seen %@ days before departure. With 14 or more days' notice, no compensation is due.", noticeDays)
                close -> tr("Seen %@ days before departure. The new times are close enough to the booked ones that no compensation is due.", noticeDays)
                else -> tr("Seen %@ days before departure. You may be owed up to %@ unless the airline told you sooner or the cause was outside its control.", noticeDays, "€$full")
            },
        )
        val amount = full.takeIf { noticeDays < 14 && !close }
        return PassengerRights.Finding(PassengerRights.Regime.Eu261, if (amount == null) tr("Refund or a new flight") else tr("Up to %@%@ compensation", "€", amount), items, amount, amount?.let { "EUR" })
    }

    companion object {
        /** Airlines nudge times by a few minutes all the time. */
        const val SMALLEST = 15
        /** Nearer than this, a later departure is a delay. */
        val AHEAD: Duration = Duration.ofHours(24)

        /** Null when nothing moved, or only on the day. */
        fun of(f: Flight): ScheduleChange? {
            if (f.source != FlightSource.Live || f.isFriend || f.phase == FlightPhase.Cancelled || f.phase == FlightPhase.Diverted) return null
            fun moved(from: Instant, to: Instant) = (Duration.between(from, to).seconds / 60.0).roundToInt()
            val departure = moved(f.departure.scheduled, f.departure.best)
            val arrival = moved(f.arrival.scheduled, f.arrival.best)
            if (abs(departure) < SMALLEST && abs(arrival) < SMALLEST) return null
            val moves = f.events.filter { it.kind == EventKind.Delay || it.kind == EventKind.Earlier }
            val noticed = moves.minOfOrNull { it.at } ?: return null
            // Moved again on the day: that is a delay, with the rules for delays.
            if (moves.any { isSoon(f, it.at) }) return null
            return ScheduleChange(departure, arrival, noticed, Duration.between(noticed, f.departure.scheduled).toDays().toInt().coerceAtLeast(0))
        }

        fun isSoon(f: Flight, at: Instant) = Duration.between(at, minOf(f.departure.scheduled, f.departure.best)) < AHEAD
    }
}
