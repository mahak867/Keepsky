package app.keepsky.core.travel

import app.keepsky.core.data.AirlineDirectory
import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.flight.FlightNumber
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.model.Airport
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.abs

/** A flight read from something handed to the app, for the person to look at. It is in no list until they add it. */
data class ImportCandidate(
    /** "BA 117", or [NO_NUMBER] for a line of a logbook that has none. */
    val number: String,
    /** At the departure airport. */
    val day: LocalDate? = null,
    val from: Airport? = null,
    val to: Airport? = null,
    val departs: Instant? = null,
    val arrives: Instant? = null,
    val seat: String? = null,
    val cabin: String? = null,
    val bookingCode: String? = null,
    val airlineName: String? = null,
    val aircraft: String? = null,
    val registration: String? = null,
    val notes: String? = null,
    val source: Source = Source.Text,
) {
    enum class Source { Text, BoardingPass, Calendar, Csv }

    companion object {
        const val NO_NUMBER = "—"
    }
}

/**
 * Reads flights out of pasted mail, a boarding pass's barcode, a calendar file and a logbook in CSV. It all happens on
 * the phone. What comes in is untrusted: sizes are capped, a field that makes no sense is dropped, and nothing here throws.
 */
class ImportParser(private val airports: AirportDatabase, private val today: LocalDate, private val locale: Locale = Locale.getDefault()) {
    private val dates = DateFinder(today, locale)

    // Mail, itineraries, chats

    fun text(text: String, source: ImportCandidate.Source = ImportCandidate.Source.Text): List<ImportCandidate> {
        val lines = text.take(MAX_TEXT).lines().map { it.take(MAX_LINE) }
        val whole = lines.joinToString("\n")
        val booking = bookingCode.find(whole)?.groupValues?.get(1)
        val out = mutableListOf<ImportCandidate>()
        val seen = mutableSetOf<String>()
        var last: DateFinder.Found? = null
        val numbers = lines.map(::flightNumbers)
        val at = numbers.indices.filter { numbers[it].isNotEmpty() }
        // Some mails write the route over the number, most under it.
        val routeAbove = at.firstOrNull()?.let { i -> codes(lines[i]).size < 2 && (i - 2 until i).any { it >= 0 && codes(lines[it]).size >= 2 } } == true
        lines.forEachIndexed { i, line ->
            val own = dates.first(line)
            own?.let { last = it }
            for (parsed in numbers[i]) {
                val near = nearby(i, at, routeAbove).filter { it in lines.indices }
                val around = near.map { lines[it] }
                val route = around.map(::codes).firstOrNull { it.size >= 2 } ?: codes(near.sorted().joinToString("\n") { lines[it] })
                if (route.size < 2 && !line.contains("flight", ignoreCase = true)) continue
                val found = own ?: around.drop(1).firstNotNullOfOrNull(dates::first) ?: last
                val number = "${parsed.airline} ${parsed.number}"
                if (!seen.add("$number|${found?.day}") || out.size >= MAX_FLIGHTS) continue
                val from = route.firstOrNull()
                val time = found?.time ?: around.firstNotNullOfOrNull(DateFinder::departureIn)
                val to = route.getOrNull(1)
                val departs = if (found != null && time != null && from != null) found.day.atTime(time).atZone(from.zone).toInstant() else null
                out += ImportCandidate(
                    number, found?.day, from, to, departs = departs,
                    arrives = if (departs != null && to != null) around.firstNotNullOfOrNull(DateFinder::arrivalIn)?.let { landing(departs, from!!, to, it) } else null,
                    seat = around.firstNotNullOfOrNull { seat.find(it)?.groupValues?.get(1)?.uppercase() }, bookingCode = booking, source = source,
                )
            }
        }
        return out
    }

    /** Mails give the clock where you land, and often no day: the day that fits the distance, or null when none does. */
    private fun landing(departs: Instant, from: Airport, to: Airport, clock: LocalTime): Instant? {
        val typical = GeoMath.typicalBlockMinutes(GeoMath.distanceKm(from.coord, to.coord)).toLong()
        val day = departs.atZone(to.zone).toLocalDate()
        return (-1L..2L).map { day.plusDays(it).atTime(clock).atZone(to.zone).toInstant() }
            .minBy { abs(Duration.between(departs, it).toMinutes() - typical) }
            .takeIf { it > departs && abs(Duration.between(departs, it).toMinutes() - typical) <= 180 }
    }

    private fun flightNumbers(line: String): List<FlightNumber.Parts> = flightNumber.findAll(line).mapNotNull { m ->
        FlightNumber.parse(m.value)?.takeIf { isAirline(it.airline, m.groupValues[1], spaced = m.groupValues[2].isNotEmpty()) }
    }.toList()

    /** The line of a flight and the two on each side, the likeliest first, without those that are another flight's. */
    private fun nearby(i: Int, flights: List<Int>, routeAbove: Boolean): List<Int> {
        val here = flights.binarySearch(i)
        val before = flights.getOrNull(here - 1) ?: -9
        val after = flights.getOrNull(here + 1) ?: (i + 9)
        val above = listOf(i - 1, i - 2).filter { it > if (routeAbove) before else before + 2 }
        val below = listOf(i + 1, i + 2).filter { it < if (routeAbove) after - 2 else after }
        return listOf(i) + if (routeAbove) above + below else below + above
    }

    /** "at 10" and "MAR 14" look like flight numbers too. */
    private fun isAirline(code: String, written: String, spaced: Boolean): Boolean = when {
        code in notCodes -> false
        code.length == 3 -> AirlineDirectory.airline(code) != null
        code in shortWords -> !spaced || written == code
        else -> !spaced || written == code || AirlineDirectory.airline(code) != null
    }

    /** Different airports in the order they are written. Codes in capitals count first; others only when there are too few. */
    private fun codes(text: String): List<Airport> {
        fun read(from: String, strict: Boolean) = airportCode.findAll(from).mapNotNull { m ->
            val c = m.value
            val inBrackets = from.getOrNull(m.range.first - 1) == '(' && from.getOrNull(m.range.last + 1) == ')'
            if (inBrackets || c !in notCodes && (strict || c !in loose)) airports.airport(c) else null
        }.distinctBy { it.code }.take(2).toList()
        return read(text, strict = true).takeIf { it.size >= 2 } ?: read(text.uppercase(), strict = false).takeIf { it.size >= 2 } ?: read(text, strict = true)
    }

    // A boarding pass

    fun boardingPass(raw: String): List<ImportCandidate> =
        when (val r = BoardingPass.parse(raw.trim('\r', '\n', '\t'), today) { code -> airports.airport(code)?.takeIf { it.iata == code } }) {
            is BoardingPass.Result.Failed -> emptyList()
            is BoardingPass.Result.Read -> r.pass.legs.map {
                ImportCandidate(it.displayNumber, it.day, it.from, it.to, seat = it.seat, cabin = BoardingPass.cabin(it.compartment), bookingCode = it.bookingCode, source = ImportCandidate.Source.BoardingPass)
            }
        }

    // A calendar file

    fun calendar(text: String): List<ImportCandidate> {
        val lines = mutableListOf<StringBuilder>()
        // A line that starts with a space or a tab goes on from the one before it.
        for (raw in text.lineSequence()) {
            if (raw.startsWith(' ') || raw.startsWith('\t')) lines.lastOrNull()?.takeIf { it.length < MAX_TEXT }?.append(raw, 1, raw.length)
            else lines += StringBuilder(raw)
        }
        val out = mutableListOf<ImportCandidate>()
        val seen = mutableSetOf<String>()
        var event: MutableMap<String, Property>? = null
        for (line in lines) {
            if (out.size >= MAX_FLIGHTS) break
            if (line.equalsText("BEGIN:VEVENT")) { event = mutableMapOf(); continue }
            val open = event ?: continue
            if (!line.equalsText("END:VEVENT")) { property(line.toString())?.let { (name, p) -> open.putIfAbsent(name, p) }; continue }
            event = null
            if (open["STATUS"]?.value.equals("CANCELLED", ignoreCase = true)) continue
            for (c in inEvent(open)) if (seen.add("${c.number}|${c.day}")) out += c
        }
        return out
    }

    private fun StringBuilder.equalsText(other: String) = length <= other.length + 2 && toString().trim().equals(other, ignoreCase = true)

    private class Property(val params: Map<String, String>, val value: String)

    private fun inEvent(e: Map<String, Property>): List<ImportCandidate> {
        fun value(name: String) = e[name]?.value.orEmpty().replace("\\\\", "\u0000").replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace('\u0000', '\\')
        val title = value("SUMMARY")
        // The title is the surest place for the number and the route, so it is read alone before the rest.
        val found = text(title, ImportCandidate.Source.Calendar).filter { it.from != null || value("DESCRIPTION").isEmpty() }.ifEmpty {
            text(listOf(title, value("LOCATION"), value("DESCRIPTION")).filter { it.isNotEmpty() }.joinToString("\n"), ImportCandidate.Source.Calendar).take(1)
        }
        return found.mapNotNull { c ->
            val zone = c.from?.zone ?: ZoneId.systemDefault()
            val start = e["DTSTART"]?.let { moment(it, zone) } ?: return@mapNotNull c.takeIf { it.day != null }
            val allDay = start.second == null
            val departs = start.second
            val arrives = if (allDay || c.from == null || c.to == null) null else e["DTEND"]?.let { moment(it, c.to.zone) }?.second
                ?.takeIf { it > departs && Duration.between(departs, it) <= Duration.ofHours(22) }
            // An event for the whole day says nothing about the time.
            c.copy(day = departs?.atZone(zone)?.toLocalDate() ?: start.first, departs = departs?.takeIf { c.from != null }, arrives = arrives)
        }
    }

    /** `DTSTART;TZID=Europe/London:20270314T082500`. The value starts at the first colon outside quotes. */
    private fun property(line: String): Pair<String, Property>? {
        var quoted = false
        val colon = line.indexOfFirst { ch -> if (ch == '"') quoted = !quoted; ch == ':' && !quoted }
        if (colon <= 0) return null
        val head = line.substring(0, colon).split(';')
        val params = head.drop(1).mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { (k, v) -> k.uppercase() to v.trim('"') } }.toMap()
        return head[0].uppercase() to Property(params, line.substring(colon + 1))
    }

    /** The day, and the moment when it isn't a whole day. A time without a zone is the airport's. */
    private fun moment(p: Property, floating: ZoneId): Pair<LocalDate, Instant?>? = try {
        val v = p.value.trim()
        if (v.length == 8 || p.params["VALUE"] == "DATE") LocalDate.parse(v.take(8), DateTimeFormatter.BASIC_ISO_DATE) to null
        else {
            val local = LocalDateTime.parse(v.removeSuffix("Z"), stamp)
            val zone = if (v.endsWith("Z")) ZoneOffset.UTC else p.params["TZID"].let { if (it == null) floating else CalendarZones.find(it) }
            // A clock nobody can place gives the day only, and the person is asked for the time.
            local.toLocalDate() to zone?.let { local.atZone(it).toInstant() }
        }
    } catch (_: DateTimeParseException) {
        null
    }

    // A logbook: myFlightradar24, OpenFlights, App in the Air, FlightMemory, Logmyflight, JetLovers, Flighty, Keepsky or a spreadsheet

    fun csv(text: String): List<ImportCandidate> {
        val all = rows(text.removePrefix("\uFEFF"))
        // Some files start with a title before the names of the columns.
        val top = all.take(4).indexOfFirst { r -> r.any { it.trim().lowercase() in ends } }.coerceAtLeast(0)
        val header = all.getOrNull(top)?.map { h -> h.lowercase().replace('_', ' ').filter { it !in "()" }.trim() } ?: return emptyList()
        val lines = all.drop(top + 1).take(MAX_FLIGHTS)

        /** The exact name first, in the order given; then a longer name that holds it, unless it also holds a word to [avoid]. */
        fun column(names: String, avoid: String = "", not: Int? = null): Int? {
            val wanted = names.split(',')
            val no = avoid.split(',').filter { it.isNotEmpty() }
            wanted.forEach { n -> header.indexOf(n).takeIf { it >= 0 && it != not }?.let { return it } }
            wanted.filter { it.length >= 4 }.forEach { n -> header.indices.firstOrNull { i -> i != not && n in header[i] && no.none { it in header[i] } }?.let { return it } }
            return null
        }
        val from = column("from,origin,departure airport,dep airport,from airport,origin airport,airport from,departure,dep,depart,from iata,from code", "date,time,oid") ?: return emptyList()
        val to = column("to,destination,arrival airport,arr airport,to airport,destination airport,airport to,arrival,arr,to iata,to code", "date,time,oid", from) ?: return emptyList()
        val date = column("date,flight date,departure date,dep date,date local,depart date,date of flight,day", "arr,update,created,oid")
        val number = column("flight number,flight no,flightno,flight nr,flight num,flight,flight code,flight #,flt no,flight n°", "date,time,class,reason,duration,distance,oid,aircraft")
        val airline = column("airline,airline name,carrier,operator", "id,oid")
        val seat = column("seat number,seat no,seat,seat nr", "type,class")
        val cabin = column("flight class,class,cabin,cabin class,travel class,seat class,seat type", "oid")
        val aircraft = column("aircraft type,aircraft,plane type,plane,equipment,aircraft model,type", "reg,tail,oid,seat,id")
        val registration = column("registration,reg,reg.,tail,tail number,tailnumber,aircraft registration,plane registration")
        val out = column("dep time,departure time,gate departure scheduled,departure time local,std,time", "arr,duration,flight,oid,date")
        val into = column("arr time,arrival time,gate arrival scheduled,arrival time local,sta", "dep,duration,oid")
        val note = column("note,notes,comment,comments,remarks,memo")

        // One date past the twelfth tells how the whole file writes them.
        val written = date?.let { d -> lines.mapNotNull { slashed.find(it.getOrNull(d).orEmpty()) } }.orEmpty()
        val dayFirst = when {
            written.any { it.groupValues[1].toInt() > 12 } -> true
            written.any { it.groupValues[2].toInt() > 12 } -> false
            else -> dates.dayFirst
        }

        fun day(cell: String): LocalDate? {
            val t = cell.trim()
            slashed.find(t)?.let { m -> return dates.numeric(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt(), dayFirst) }
            if (t.length == 8 && t.all(Char::isDigit)) return try { LocalDate.parse(t, DateTimeFormatter.BASIC_ISO_DATE) } catch (_: DateTimeParseException) { null }
            return dates.first(t)?.day
        }
        /** A cell with a time, or a whole date and time of its own. */
        fun time(cell: String): Pair<LocalDate?, LocalTime>? {
            DateFinder.timeIn(cell)?.let { return null to it }
            val t = cell.replace('T', ' ')
            val clock = Regex("\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[APap][Mm])?").find(t)?.value?.let(DateFinder::timeIn) ?: return null
            return day(t.substringBefore(' ')) to clock
        }

        return lines.mapNotNull { r ->
            fun cell(i: Int?) = i?.let(r::getOrNull)?.trim()?.take(MAX_CELL)?.ifEmpty { null }
            val a = cell(from)?.let(::airportIn) ?: return@mapNotNull null
            val b = cell(to)?.let(::airportIn) ?: return@mapNotNull null
            val leaves = cell(out)?.let(::time)
            val on = cell(date)?.let(::day) ?: leaves?.first
            val departs = leaves?.let { (d, t) -> (d ?: on)?.atTime(t)?.atZone(a.zone)?.toInstant() }
            val arrives = cell(into)?.let(::time)?.let { (d, t) ->
                val base = departs ?: on?.atStartOfDay(a.zone)?.toInstant() ?: return@let null
                var at = (d ?: base.atZone(a.zone).toLocalDate()).atTime(t).atZone(b.zone)
                // A time before it left is on the next day; one more than a day later was no arrival.
                if (at.toInstant() <= base) at = at.plusDays(1)
                at.toInstant().takeIf { Duration.between(base, it) <= Duration.ofHours(24) }
            }
            ImportCandidate(
                cell(number)?.let(FlightNumber::display)?.take(12) ?: ImportCandidate.NO_NUMBER, on, a, b, departs, arrives, cell(seat)?.take(5), cell(cabin)?.let(::cabinName),
                airlineName = cell(airline), aircraft = cell(aircraft), registration = cell(registration)?.take(12), notes = cell(note), source = ImportCandidate.Source.Csv,
            )
        }
    }

    /** "LHR", "EGLL", "LHR/EGLL" or "London Heathrow (LHR/EGLL)". What is in brackets comes first. */
    private fun airportIn(cell: String): Airport? {
        val inside = cell.substringAfterLast('(', "").substringBefore(')')
        return listOf(inside, cell).firstNotNullOfOrNull { part ->
            val bare = part.trim()
            (if (bare.length in 3..4 && ' ' !in bare) airports.airport(bare) else null) ?: anyCode.findAll(part).firstNotNullOfOrNull { airports.airport(it.value) }
        }
    }

    /** Words, OpenFlights' letters or myFlightradar24's digits. */
    private fun cabinName(cell: String): String = when (cell.lowercase()) {
        "y", "1", "e" -> "Economy"
        "w", "4" -> "Premium economy"
        "c", "j", "2" -> "Business"
        "f", "3" -> "First"
        else -> cell.take(24)
    }

    private fun rows(text: String): List<List<String>> {
        val start = text.take(2000)
        val separator = listOf(',', ';', '\t').maxBy { s -> start.count { it == s } }
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        fun endCell() { if (row.size < MAX_COLUMNS) row += cell.toString(); cell.clear() }
        fun endRow() { endCell(); if (row.size > 1 || row[0].isNotEmpty()) rows += row; row = mutableListOf() }
        var i = 0
        while (i < text.length && rows.size <= MAX_FLIGHTS + 4) {
            val ch = text[i++]
            when {
                quoted && ch == '"' -> if (text.getOrNull(i) == '"') { cell.append('"'); i++ } else quoted = false
                quoted -> cell.append(ch)
                ch == '"' -> quoted = true
                ch == separator -> endCell()
                ch == '\n' -> endRow()
                ch != '\r' -> cell.append(ch)
            }
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    companion object {
        /** No booking mail comes near this. */
        const val MAX_TEXT = 200_000
        private const val MAX_LINE = 2_000
        private const val MAX_CELL = 500
        /** Longer than any logbook. */
        const val MAX_FLIGHTS = 5_000
        private const val MAX_COLUMNS = 200

        private val flightNumber = Regex("(?<![\\p{L}\\d])((?:[A-Za-z]\\d|\\d[A-Za-z]|[A-Za-z]{2})[A-Za-z]?)([\\s-]{0,3})\\d{1,4}(?![\\p{L}\\d:/])")
        private val airportCode = Regex("(?<![\\p{L}\\d])[A-Z]{3}(?![\\p{L}\\d])")
        private val anyCode = Regex("\\b[A-Z]{3,4}\\b")
        private val bookingCode = Regex("(?i:confirmation|booking|record locator|pnr|reference)[^A-Za-z0-9]{0,20}(?:(?i:code|number|reference|ref|no|is)[^A-Za-z0-9]{0,10}){0,3}([A-Z0-9]{6})\\b")
        private val seat = Regex("(?i)seat[^0-9]{0,6}([0-9]{1,2}[A-K])\\b")
        private val slashed = Regex("^\\s*(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4}|\\d{2})\\b")
        private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
        private val ends = setOf("from", "origin", "to", "destination", "departure", "dep", "arrival", "arr")

        private fun words(text: String) = text.split(' ').toSet()
        /** Never an airport or an airline here, unless it stands in brackets. */
        private val notCodes = words("THE AND FOR YOU ARE NOT PNR REF USD EUR GBP INR VIA NEW TBA TBD ETA ETD UTC GMT JAN FEB MAR APR MAY JUN JUL AUG SEP OCT NOV DEC MON TUE WED THU FRI SAT SUN PM AM DEP ARR ROW NO")
        /** English words that are airport codes as well: taken for one only when written in capitals between other words. */
        private val loose = words("BUT SET ALL TOO KEY NON AIR HAS HAD CAN ONE TWO DAY OUR OUT ANY GET NOW PER TAX FEE BAG END SEE USE WAS WHO WAY OLD YES HIS HER ITS HOW LET SAY SHE TRY ASK BIG MAN SEA SIR ACT ADD AGE AGO ART BAD BED BIT BOX BOY BUS BUY CAR CUT DID EAT FAR FEW FIT FLY FUN GOT GUY HIT HOT JOB LAW LAY LEG LOT LOW MAP MET MOM DAD OFF OIL OWN PAY PUT RAN RED RUN SIT SIX SKY SON TEN TOP WAR WIN YET")
        /** Two-letter words that are airline codes too. With a space before the number they only count in capitals. */
        private val shortWords = words("AT ON OF TO IN BY IS OR AS IF BE WE DE LA EL UM IT SO UP US ES EN SE MY ME GO HE DO AN AB AM ZU")
    }
}
