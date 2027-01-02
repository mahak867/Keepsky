package app.keepsky.core.flight

import app.keepsky.core.i18n.Languages
import app.keepsky.core.i18n.tr
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/** Times, dates and amounts as the reader's language writes them. A clock time is always the airport's, never the phone's. */
object Fmt {
    /** The phone's own 12 or 24-hour choice. The app sets it at start; null follows the language. */
    @Volatile var clock24: Boolean? = null
    /** What you picked for Keepsky instead; null goes with the phone. */
    @Volatile var chosen24: Boolean? = null
    val is24: Boolean? get() = chosen24 ?: clock24

    // Patterns

    private enum class Shape { Time12, Time24, Day, ShortDay, DayYear }

    private val formatters = ConcurrentHashMap<Pair<Shape, Locale>, DateTimeFormatter>()

    private fun formatter(shape: Shape, locale: Locale): DateTimeFormatter = formatters.getOrPut(shape to locale) {
        val pattern = when (shape) {
            Shape.Time12 -> clockPattern(locale).takeIf { 'a' in it } ?: if (locale.language in setOf("zh", "ja")) "ah:mm" else "h:mm a"
            Shape.Time24 -> clockPattern(locale).takeIf { 'H' in it } ?: "HH:mm"
            Shape.Day -> datePattern(locale, year = false)
            Shape.ShortDay -> datePattern(locale, year = false).replace(WEEKDAY, "").trim()
            Shape.DayYear -> datePattern(locale, year = true)
        }
        DateTimeFormatter.ofPattern(pattern, locale)
    }

    private fun clockPattern(locale: Locale): String =
        DateTimeFormatterBuilder.getLocalizedDateTimePattern(null, FormatStyle.SHORT, IsoChronology.INSTANCE, locale)
            .replace('\u202F', ' ').replace('\u00A0', ' ')
            .replace('B', 'a') // "in the evening" markers, which older phones can't format

    /** Day and month in the order the language uses. */
    private fun datePattern(locale: Locale, year: Boolean): String {
        val cjk = when (locale.language) {
            "zh", "ja" -> "M月d日" to "yyyy年M月d日"
            "ko" -> "M월 d일" to "yyyy년 M월 d일"
            else -> null
        }
        if (cjk != null) return if (year) cjk.second else if (locale.language == "ja") "${cjk.first}(EEE)" else "${cjk.first} EEE"
        if (locale.language == "de") return if (year) "d. MMM yyyy" else "EEE, d. MMM"
        val short = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null, IsoChronology.INSTANCE, locale)
        val monthFirst = short.indexOf('M') < short.indexOf('d') && !short.startsWith("y")
        return when {
            monthFirst -> if (year) "MMM d, yyyy" else "EEE, MMM d"
            else -> if (year) "d MMM yyyy" else "EEE d MMM"
        }
    }

    private val WEEKDAY = Regex("\\(EEE\\)|EEE,?")

    // Clock and calendar

    fun uses24Hour(locale: Locale = Languages.locale): Boolean = 'a' !in clockPattern(locale)

    /** "14:05" or "2:05 PM" on the clock at [zone]. */
    fun time(at: Instant, zone: ZoneId, use24Hour: Boolean? = is24, locale: Locale = Languages.locale): String {
        val shape = if (use24Hour ?: uses24Hour(locale)) Shape.Time24 else Shape.Time12
        return formatter(shape, locale).format(at.atZone(zone))
    }

    /** "Mon 1 Jun". */
    fun day(at: Instant, zone: ZoneId, locale: Locale = Languages.locale): String = formatter(Shape.Day, locale).format(at.atZone(zone))

    /** "1 Jun". */
    fun shortDay(at: Instant, zone: ZoneId, locale: Locale = Languages.locale): String = formatter(Shape.ShortDay, locale).format(at.atZone(zone))

    /** "1 Jun 2026". */
    fun dayYear(at: Instant, zone: ZoneId, locale: Locale = Languages.locale): String = formatter(Shape.DayYear, locale).format(at.atZone(zone))

    /** "June 2026", or without the year "June". */
    fun month(of: YearMonth, year: Boolean = true, locale: Locale = Languages.locale): String {
        val (whole, short) = when (locale.language) {
            "zh", "ja" -> "yyyy年M月" to "M月"
            "ko" -> "yyyy년 M월" to "M월"
            else -> "LLLL yyyy" to "LLLL"
        }
        return DateTimeFormatter.ofPattern(if (year) whole else short, locale).format(of)
    }

    /** "+1" when the arrival is on a later local date than the departure, "-1" for an earlier one, null for the same day. */
    fun dayOffset(from: Instant, fromZone: ZoneId, to: Instant, toZone: ZoneId): String? {
        val days = ChronoUnit.DAYS.between(from.atZone(fromZone).toLocalDate(), to.atZone(toZone).toLocalDate())
        return if (days == 0L) null else if (days > 0) "+$days" else "$days"
    }

    // Zones

    private val zoneNames = DateTimeFormatter.ofPattern("zzz", Locale.US)
    private val americanNames = setOf("EST", "EDT", "CST", "CDT", "MST", "MDT", "PST", "PDT", "AKST", "AKDT", "HST")
    // Older names still in use for cities that have since changed them in English.
    private val renamed = mapOf("Calcutta" to "Kolkata", "Saigon" to "Ho Chi Minh", "Katmandu" to "Kathmandu", "Rangoon" to "Yangon", "Kiev" to "Kyiv")

    /**
     * Names the clock a time is on: "EDT", "BST" or "GMT" where people use those, otherwise the place ("Delhi time")
     * rather than a raw offset. Short names shared by several countries ("IST") are never used.
     */
    fun zoneLabel(at: Instant, zone: ZoneId, place: String? = null): String {
        val id = zone.id
        val offset = zone.rules.getOffset(at)
        if (id == "Europe/London") return if (offset == ZoneOffset.UTC) "GMT" else "BST"
        if (id.startsWith("America/") || id.startsWith("US/") || id.startsWith("Canada/") || id == "Pacific/Honolulu") {
            val name = zoneNames.format(at.atZone(zone))
            if (name in americanNames) return name
        }
        if (offset == ZoneOffset.UTC) return "GMT"
        val named = place?.trim()?.ifEmpty { null } ?: zoneCity(id) ?: return "GMT${offset.id}"
        return tr("%@ time", named)
    }

    /** "Asia/Tokyo" is "Tokyo"; null for a zone that names no place. */
    fun zoneCity(id: String): String? {
        val parts = id.split('/')
        if (parts.size < 2 || parts[0] == "Etc" || parts[0] == "SystemV") return null
        return (renamed[parts.last()] ?: parts.last()).replace('_', ' ').ifEmpty { null }
    }

    /** "3:52 AM" when that clock matches the phone's, "3:52 AM Amsterdam time" when the airport is somewhere else. */
    fun timeNamingZone(at: Instant, zone: ZoneId, place: String? = null, device: ZoneId = ZoneId.systemDefault()): String {
        val text = time(at, zone)
        return if (zone.rules.getOffset(at) == device.rules.getOffset(at)) text else "$text ${zoneLabel(at, zone, place)}"
    }

    // Spans of time

    /** "45m" or "2h 05m", without a sign. */
    fun duration(span: Duration): String {
        val m = (abs(span.seconds) / 60.0).roundToInt()
        return if (m < 60) tr("%@m", m) else tr("%@h %@m", m / 60, (m % 60).toString().padStart(2, '0'))
    }

    /** As [duration], and from a day up "2d 17h". */
    fun long(span: Duration): String = span.toHours().let { if (it < 24) duration(span) else tr("%@d %@h", it / 24, it % 24) }

    /** Total time in the air, one way everywhere: "5h 12m" under a day, whole hours from a day up ("46h"). */
    fun flightTime(hours: Double): String {
        val m = maxOf(0, (hours * 60).roundToInt())
        return if (m >= 24 * 60) tr("%@h", (m / 60.0).roundToInt()) else tr("%@h %@m", m / 60, m % 60)
    }

    /** "38 min" under an hour, "2h 30m" from there. */
    fun minutes(count: Int): String {
        val m = maxOf(0, count)
        return if (m < 60) tr("%@ min", m) else duration(Duration.ofMinutes(m.toLong()))
    }

    /** "in 2h 05m", "now" or "2h 05m ago". */
    fun relative(at: Instant, now: Instant): String {
        val left = Duration.between(now, at)
        return if (abs(left.seconds) < 60) tr("now") else if (left.isNegative) tr("%@ ago", duration(left)) else tr("in %@", duration(left))
    }

    /** "just now", "4m ago" or, from two days on, "5 days ago". */
    fun ago(at: Instant, now: Instant): String {
        val age = Duration.between(at, now)
        return if (age.seconds < 60) tr("just now") else if (age.toDays() >= 2) tr("%@ days ago", age.toDays()) else tr("%@ ago", duration(age))
    }

    /** "25m late", "10m early", or "On time" within five minutes. */
    fun delay(minutes: Int): String {
        val span = duration(Duration.ofMinutes(minutes.toLong()))
        return if (minutes >= 5) tr("%@ late", span) else if (minutes <= -5) tr("%@ early", span) else tr("On time")
    }

    // Amounts

    fun number(value: Double, digits: Int = 0, locale: Locale = Languages.locale): String =
        NumberFormat.getNumberInstance(locale).apply { minimumFractionDigits = digits; maximumFractionDigits = digits }.format(value)

    /** "12°C", or "54°F" in the few countries that say it that way. */
    fun temperature(celsius: Double, country: String = Locale.getDefault().country): String =
        if (country in FAHRENHEIT) "${(celsius * 9 / 5 + 32).roundToInt()}°F" else "${celsius.roundToInt()}°C"

    private val FAHRENHEIT = setOf("US", "BS", "BZ", "KY", "LR", "FM", "MH", "PW", "PR", "GU", "VI")

    /** "5,540 km" or "3,442 mi". */
    fun distance(km: Double, miles: Boolean, locale: Locale = Languages.locale): String =
        if (miles) tr("%@ mi", number(km / 1.609344, locale = locale)) else tr("%@ km", number(km, locale = locale))
}
