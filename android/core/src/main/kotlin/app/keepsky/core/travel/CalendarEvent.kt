package app.keepsky.core.travel

import app.keepsky.core.model.Flight
import java.time.Instant
import java.time.ZoneId

/** What the phone's calendar is handed for a flight. The person sees it there and saves it, or doesn't. */
data class CalendarEvent(
    val title: String,
    val start: Instant,
    val end: Instant,
    /** The clock both times are shown on: the departure airport's. */
    val zone: ZoneId,
    val place: String,
    val notes: String,
) {
    companion object {
        /** [notes] is the text you would share, which leaves out the seat and the booking code. */
        fun of(f: Flight, notes: String): CalendarEvent {
            val a = f.departure.airport
            return CalendarEvent(
                title = "✈︎ ${f.number} ${a.code} → ${f.arrival.airport.code}",
                start = f.departure.best, end = maxOf(f.arrival.best, f.departure.best), zone = a.zone,
                place = listOfNotNull(a.name.ifEmpty { a.code }, Places.terminalLabel(f.departure.terminal)).joinToString(", "),
                notes = notes,
            )
        }
    }
}
