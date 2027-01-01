package app.keepsky.core.travel

import app.keepsky.core.data.AirlineDirectory
import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.flight.FlightNumber
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.LookupResult
import app.keepsky.core.flight.sameFlightKey
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Aircraft
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightSource
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/**
 * Text someone pasted, opened or shared to the app. [name] and [type] are what the sender says about it, and only a hint.
 * [passes] is what the barcodes of boarding passes in a picture or a PDF say.
 */
data class SharedText(val text: String, val name: String? = null, val type: String? = null, val passes: List<String> = emptyList()) {
    enum class Kind { BoardingPass, Calendar, Csv, Text }

    val kind: Kind
        get() {
            val start = text.trimStart('\uFEFF', ' ', '\r', '\n', '\t')
            val ending = name?.substringAfterLast('.', "")?.lowercase()
            return when {
                start.startsWith("BEGIN:VCALENDAR", ignoreCase = true) -> Kind.Calendar
                text.length <= BoardingPass.MAX_LENGTH && pass.containsMatchIn(start) -> Kind.BoardingPass
                ending == "csv" || type in csvTypes -> Kind.Csv
                else -> Kind.Text
            }
        }

    companion object {
        /** A bigger file is no booking and no logbook, and isn't read. */
        const val MAX_BYTES = 10_000_000
        private val pass = Regex("^M[1-4][A-Z/][A-Z './-]{19}[E ]")
        private val csvTypes = setOf("text/csv", "text/comma-separated-values", "application/csv")

        /** Null when it isn't text. Old spreadsheets don't write UTF-8. */
        fun decode(bytes: ByteArray): String? {
            fun starts(vararg b: Int) = bytes.size >= b.size && b.indices.all { bytes[it] == b[it].toByte() }
            val text = when {
                starts(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
                starts(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
                else -> String(bytes, Charsets.UTF_8).takeIf { '\uFFFD' !in it } ?: String(bytes, Charsets.ISO_8859_1)
            }
            return text.takeIf { '\u0000' !in it }
        }
    }
}

/** Turns what was read into flights, one tap at a time. */
object Import {
    enum class State {
        /** Everything is there. */
        Ready,
        /** The number and the day are enough to look the rest up. */
        LookUp,
        /** A flight still to come needs its departure time, or its countdown would be made up. */
        NeedsTime,
        /** Not enough to go on. */
        Incomplete,
    }

    /** Slow for a long logbook, so call it away from the screen's thread. */
    fun read(shared: SharedText, airports: AirportDatabase, today: LocalDate): List<ImportCandidate> {
        val parser = ImportParser(airports, today)
        runCatching { shared.passes.flatMap(parser::boardingPass) }.getOrDefault(emptyList()).ifEmpty { null }?.let { return it }
        return runCatching {
            when (shared.kind) {
                SharedText.Kind.BoardingPass -> parser.boardingPass(shared.text.trim('\uFEFF', '\r', '\n', '\t'))
                SharedText.Kind.Calendar -> parser.calendar(shared.text)
                // A list saved as plain text is still a list.
                SharedText.Kind.Csv -> parser.csv(shared.text).ifEmpty { parser.text(shared.text) }
                SharedText.Kind.Text -> parser.text(shared.text).ifEmpty { if (shared.text.length > ImportParser.MAX_TEXT) emptyList() else parser.csv(shared.text) }
            }
        }.getOrDefault(emptyList())
    }

    fun state(c: ImportCandidate, today: LocalDate, canLookUp: Boolean): State {
        val numbered = FlightNumber.parse(c.number) != null
        val ends = c.from != null && c.to != null && c.from.code != c.to.code
        return when {
            c.day == null -> State.Incomplete
            shouldLookUp(c, today, canLookUp) -> State.LookUp
            !ends || !numbered && c.day >= today -> State.Incomplete
            c.departs == null && c.day >= today -> State.NeedsTime
            else -> State.Ready
        }
    }

    /** What names the flight it would become, as the store has it. Null while its airport or day is missing. */
    fun key(c: ImportCandidate): String? = if (c.from == null || c.day == null) null else sameFlightKey(c.from, c.day, c.number, c.to)

    /** Live data is for flights still to come, or just gone. A logbook is taken as it is, whatever it holds. */
    private fun shouldLookUp(c: ImportCandidate, today: LocalDate, canLookUp: Boolean): Boolean {
        if (!canLookUp || c.day == null || FlightNumber.parse(c.number) == null) return false
        return c.day >= today.minusDays(1) || c.source != ImportCandidate.Source.Csv && (c.from == null || c.to == null)
    }

    fun withTime(c: ImportCandidate, time: LocalTime): ImportCandidate =
        if (c.day == null || c.from == null) c else c.copy(departs = c.day.atTime(time).atZone(c.from.zone).toInstant(), arrives = null)

    /** The flight as it was read, or null when its ends or its day are missing. */
    fun flight(c: ImportCandidate): Flight? {
        val from = c.from ?: return null
        val to = c.to?.takeIf { it.code != from.code } ?: return null
        // A past flight without a time is put at noon, so it stays on its day. Its delays are never counted.
        val leaves = c.departs ?: c.day?.atTime(12, 0)?.atZone(from.zone)?.toInstant() ?: return null
        val usual = Duration.ofMinutes(GeoMath.typicalBlockMinutes(GeoMath.distanceKm(from.coord, to.coord)).toLong())
        val code = FlightNumber.parse(c.number)?.airline.orEmpty()
        return Flight(
            number = c.number, airlineName = c.airlineName ?: AirlineDirectory.airline(code)?.name.orEmpty(), airlineIata = code,
            departure = Endpoint(from, leaves), arrival = Endpoint(to, c.arrives?.takeIf { it > leaves } ?: (leaves + usual)),
            aircraft = if (c.aircraft != null || c.registration != null) Aircraft(registration = c.registration, model = c.aircraft) else null,
            seat = c.seat, cabin = c.cabin, bookingCode = c.bookingCode, notes = c.notes,
            source = FlightSource.Manual,
            sourceName = when (c.source) {
                ImportCandidate.Source.Text -> tr("Pasted text")
                ImportCandidate.Source.BoardingPass -> tr("Boarding pass")
                ImportCandidate.Source.Calendar -> tr("Calendar")
                ImportCandidate.Source.Csv -> tr("CSV import")
            },
        )
    }

    /** Looks [c] up when that helps, and falls back to what was read. Null when neither gives a flight. */
    suspend fun resolve(c: ImportCandidate, flights: FlightsModel, today: LocalDate, canLookUp: Boolean): Flight? {
        val day = c.day
        if (day != null && shouldLookUp(c, today, canLookUp)) {
            val legs = (flights.lookUp(c.number, day) as? LookupResult.Found)?.flights.orEmpty()
            val hit = legs.firstOrNull { it.departure.airport.code == c.from?.code } ?: legs.firstOrNull().takeIf { c.from == null }
            if (hit != null) return hit.copy(seat = c.seat, cabin = c.cabin, bookingCode = c.bookingCode, notes = c.notes)
        }
        return flight(c).takeIf { state(c, today, canLookUp = false) == State.Ready }
    }
}
