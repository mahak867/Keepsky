package app.keepsky.core.travel

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** The phone's own events written the way a calendar file has them, so that one reader does for both. */
object CalendarText {
    data class Event(val title: String, val place: String, val notes: String, val start: Instant, val end: Instant, val allDay: Boolean)

    const val MOST = 5_000
    private const val LONGEST = 4_000
    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
    /** Whole days start at midnight UTC. */
    private val day = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC)

    private fun clean(s: String) = s.take(LONGEST).replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace(Regex("\r\n|\r|\n"), "\\\\n")

    fun of(events: List<Event>): String = buildString {
        append("BEGIN:VCALENDAR\n")
        for (e in events.take(MOST)) {
            append("BEGIN:VEVENT\nSUMMARY:").append(clean(e.title)).append("\nLOCATION:").append(clean(e.place)).append("\nDESCRIPTION:").append(clean(e.notes))
            if (e.allDay) append("\nDTSTART;VALUE=DATE:").append(day.format(e.start)) else append("\nDTSTART:").append(stamp.format(e.start)).append("\nDTEND:").append(stamp.format(e.end))
            append("\nEND:VEVENT\n")
        }
        append("END:VCALENDAR\n")
    }
}
