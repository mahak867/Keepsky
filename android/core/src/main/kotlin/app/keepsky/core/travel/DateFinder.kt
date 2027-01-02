package app.keepsky.core.travel

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/** Finds dates and times in what people paste: "2027-03-14", "Sat 14 Mar", "March 14, 2027", "14/03/27 08:25". */
class DateFinder(private val today: LocalDate, locale: Locale = Locale.getDefault()) {
    /** [at] is where in the text it stands. */
    data class Found(val day: LocalDate, val time: LocalTime?, val at: IntRange)

    /** How this phone's country writes 3/4. */
    val dayFirst = locale.country !in setOf("US", "PH", "FM", "MH", "PW")

    private val months: Map<String, Int> = buildMap {
        for (m in Month.entries) for (l in listOf(locale, Locale.ENGLISH)) for (s in listOf(TextStyle.FULL, TextStyle.SHORT)) {
            m.getDisplayName(s, l).lowercase().trimEnd('.').takeIf { n -> n.length >= 3 && n.all(Char::isLetter) }?.let { put(it, m.value) }
        }
        put("sept", 9)
    }
    private val names = months.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }

    private val iso = Regex("\\b(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})(?!\\d)")
    private val dayMonth = Regex("(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?(?:\\s*-\\s*|\\.?\\s*)(?:of\\s+)?($names)(?!\\p{L})\\.?(?:,?\\s*(\\d{4})(?!\\d)|-?(\\d{2})(?![\\d:]))?", RegexOption.IGNORE_CASE)
    private val monthDay = Regex("(?<!\\p{L})($names)(?!\\p{L})\\.?\\s*(\\d{1,2})(?:st|nd|rd|th)?(?![\\d:])(?:,?\\s*(\\d{4})(?!\\d))?", RegexOption.IGNORE_CASE)
    private val numbers = Regex("(?<![\\d/.])(\\d{1,2})([/.-])(\\d{1,2})\\2(\\d{4}|\\d{2})(?![\\d/])")

    fun first(text: String): Found? = all(text).firstOrNull()

    fun all(text: String): List<Found> {
        val found = mutableListOf<Pair<IntRange, LocalDate>>()
        fun take(m: MatchResult, day: LocalDate?) { if (day != null && found.none { it.first.first <= m.range.last && m.range.first <= it.first.last }) found += m.range to day }
        for (m in iso.findAll(text)) take(m, date(m.int(1), m.int(2), m.int(3)))
        for (m in dayMonth.findAll(text)) take(m, inYear(m.int(3) ?: m.int(4)?.let(::century), months[m.groupValues[2].lowercase()], m.int(1)))
        for (m in monthDay.findAll(text)) take(m, inYear(m.int(3), months[m.groupValues[1].lowercase()], m.int(2)))
        for (m in numbers.findAll(text)) take(m, numeric(m.int(1)!!, m.int(3)!!, m.int(4)!!, dayFirst))
        return found.sortedBy { it.first.first }.map { (at, day) -> Found(day, timeBeside(text, at), at) }
    }

    /** "03/04/2027" either way round. When [first] makes no date, the other way is tried. */
    fun numeric(a: Int, b: Int, y: Int, first: Boolean): LocalDate? {
        val year = if (y < 100) century(y) else y
        val ways = listOf(date(year, b, a), date(year, a, b))
        return if (first) ways[0] ?: ways[1] else ways[1] ?: ways[0]
    }

    private fun century(y: Int) = 2000 + y - if (2000 + y > today.year + 2) 100 else 0

    /** A date without its year is the one nearest ahead, or up to a month ago. */
    private fun inYear(year: Int?, month: Int?, day: Int?): LocalDate? {
        if (year != null) return date(year, month, day)
        return (today.year - 1..today.year + 1).firstNotNullOfOrNull { y -> date(y, month, day)?.takeIf { it >= today.minusDays(30) } }
    }

    /** Right after the date, or right before it: a time further off belongs to something else. */
    private fun timeBeside(text: String, at: IntRange): LocalTime? {
        val after = text.substring(at.last + 1).take(28)
        clock.find(after)?.takeIf { m -> after.substring(0, m.range.first).let { it.length <= 12 && '\n' !in it && it.none(Char::isDigit) } }?.let { return time(it) }
        val before = text.substring(maxOf(0, at.first - 24), at.first)
        return clock.findAll(before).lastOrNull()?.takeIf { m -> before.substring(m.range.last + 1).let { it.length <= 10 && '\n' !in it } }?.let(::time)
    }

    companion object {
        private val clock = Regex("(?<![\\d:.])(?:(\\d{1,2})[:.](\\d{2})(?::\\d{2})?\\s*([ap])?\\.?(?:m\\b)?|(\\d{1,2})\\s*([ap])\\.?m\\b)(?![\\d:])", RegexOption.IGNORE_CASE)
        private val lands = Regex("(?i)\\b(?:arriv\\w*|arr|lands?|landing|sta)\\b[^\\d\\n]{0,25}")
        private val leaves = Regex("(?i)\\b(?:depart\\w*|dep|leaves?|leaving|take-?off|std)\\b[^\\d\\n]{0,25}")

        private fun MatchResult.int(group: Int): Int? = groupValues.getOrNull(group)?.toIntOrNull()

        private fun date(y: Int?, m: Int?, d: Int?): LocalDate? = try {
            if (y == null || m == null || d == null || y !in 1950..2100) null else LocalDate.of(y, m, d)
        } catch (_: DateTimeException) {
            null
        }

        private fun time(m: MatchResult): LocalTime? {
            val half = (m.groupValues[3] + m.groupValues[5]).lowercase()
            val typed = m.int(1) ?: m.int(4) ?: return null
            val minute = m.int(2) ?: 0
            if (half.isNotEmpty() && typed !in 1..12) return null
            val hour = if (half.isEmpty()) typed else typed % 12 + if (half == "p") 12 else 0
            return if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null
        }

        /** The one time in a cell: "08:25", "8:25 PM", "08:25:00", "0825". */
        fun timeIn(cell: String): LocalTime? {
            val t = cell.trim()
            Regex("(\\d{2})(\\d{2})").matchEntire(t)?.let { m -> return if (m.int(1)!! < 24 && m.int(2)!! < 60) LocalTime.of(m.int(1)!!, m.int(2)!!) else null }
            return clock.matchEntire(t)?.let(::time)
        }

        /** The time after "Departs" or a word like it. */
        fun departureIn(text: String): LocalTime? = after(leaves, text)

        /** The time after "Arrives" or a word like it. */
        fun arrivalIn(text: String): LocalTime? = after(lands, text)

        private fun after(words: Regex, text: String): LocalTime? = words.findAll(text).firstNotNullOfOrNull { l ->
            val rest = text.substring(l.range.last + 1).take(12)
            clock.find(rest)?.takeIf { it.range.first == 0 }?.let(::time)
        }
    }
}
