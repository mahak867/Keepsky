package app.keepsky.core.travel

import java.time.DateTimeException
import java.time.ZoneId

/** The time zones calendar files name. Outlook uses Windows' own names, which only Windows knows. */
internal object CalendarZones {
    private val windows = mapOf(
        "India Standard Time" to "Asia/Kolkata", "Sri Lanka Standard Time" to "Asia/Colombo", "Nepal Standard Time" to "Asia/Kathmandu",
        "Bangladesh Standard Time" to "Asia/Dhaka", "Pakistan Standard Time" to "Asia/Karachi", "Arabian Standard Time" to "Asia/Dubai",
        "Arab Standard Time" to "Asia/Riyadh", "SE Asia Standard Time" to "Asia/Bangkok", "Singapore Standard Time" to "Asia/Singapore",
        "China Standard Time" to "Asia/Shanghai", "Taipei Standard Time" to "Asia/Taipei", "Tokyo Standard Time" to "Asia/Tokyo",
        "Korea Standard Time" to "Asia/Seoul", "W. Australia Standard Time" to "Australia/Perth", "AUS Eastern Standard Time" to "Australia/Sydney",
        "E. Australia Standard Time" to "Australia/Brisbane", "Cen. Australia Standard Time" to "Australia/Adelaide", "New Zealand Standard Time" to "Pacific/Auckland",
        "GMT Standard Time" to "Europe/London", "Greenwich Standard Time" to "Atlantic/Reykjavik", "W. Europe Standard Time" to "Europe/Berlin",
        "Romance Standard Time" to "Europe/Paris", "Central Europe Standard Time" to "Europe/Budapest", "Central European Standard Time" to "Europe/Warsaw",
        "E. Europe Standard Time" to "Europe/Chisinau", "GTB Standard Time" to "Europe/Bucharest", "FLE Standard Time" to "Europe/Kiev",
        "Turkey Standard Time" to "Europe/Istanbul", "Russian Standard Time" to "Europe/Moscow", "Israel Standard Time" to "Asia/Jerusalem",
        "Egypt Standard Time" to "Africa/Cairo", "South Africa Standard Time" to "Africa/Johannesburg", "E. Africa Standard Time" to "Africa/Nairobi",
        "W. Central Africa Standard Time" to "Africa/Lagos", "Eastern Standard Time" to "America/New_York", "Central Standard Time" to "America/Chicago",
        "Mountain Standard Time" to "America/Denver", "US Mountain Standard Time" to "America/Phoenix", "Pacific Standard Time" to "America/Los_Angeles",
        "Alaskan Standard Time" to "America/Anchorage", "Hawaiian Standard Time" to "Pacific/Honolulu", "Atlantic Standard Time" to "America/Halifax",
        "Newfoundland Standard Time" to "America/St_Johns", "E. South America Standard Time" to "America/Sao_Paulo", "Argentina Standard Time" to "America/Argentina/Buenos_Aires",
        "SA Pacific Standard Time" to "America/Bogota", "UTC" to "UTC", "Coordinated Universal Time" to "UTC",
    )

    /** Null when nobody can say which clock is meant. */
    fun find(name: String): ZoneId? {
        val bare = name.trim().trim('/')
        // Some calendars put their own name in front: "/citadel.org/20210210_1/Europe/London".
        val tries = listOf(windows[bare], bare, bare.split('/').takeLast(2).joinToString("/"))
        return tries.filterNotNull().firstNotNullOfOrNull { try { ZoneId.of(it) } catch (_: DateTimeException) { null } }
    }
}
