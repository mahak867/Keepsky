package app.keepsky.core.travel

import app.keepsky.core.model.Airport
import java.time.LocalDate
import java.time.Year

/**
 * The text in a boarding pass's barcode: IATA Resolution 792, format "M", 1 to 4 legs.
 *
 * All of it is untrusted, so every field is checked for length and letters, and one that is off fails the whole pass
 * instead of being guessed. The passenger's name is checked for shape and thrown away: it is not in the result.
 */
data class BoardingPass(val legs: List<Leg>, val isETicket: Boolean) {
    data class Leg(
        val bookingCode: String?,
        val from: Airport,
        val to: Airport,
        val carrier: String,
        /** Without leading zeros or a trailing letter. */
        val flightNumber: String,
        /** At the departure airport. */
        val day: LocalDate,
        val compartment: Char,
        /** "12A"; null for an infant, standby or no seat yet. */
        val seat: String?,
    ) {
        val displayNumber: String get() = "$carrier $flightNumber"
    }

    sealed interface Result {
        data class Read(val pass: BoardingPass) : Result
        data class Failed(val why: Why, val detail: String = "") : Result
    }

    enum class Why { NotBoardingPass, BadLength, BadField, UnknownAirport, DateOutOfRange }

    private class Bad(val why: Why, val detail: String = "") : Exception() {
        override fun fillInStackTrace(): Throwable = this
    }

    companion object {
        /** A real one is a few hundred letters. */
        const val MAX_LENGTH = 1_500
        /** Code 7, from 3, to 3, carrier 3, flight 5, day 3, compartment 1, seat 4, sequence 5, status 1. */
        private const val LEG = 35
        /** Days from today that a pass can be for. */
        private val WINDOW = -30L..330L

        private val name = Regex("[A-Z/][A-Z './-]*")
        private val code = Regex("[A-Z0-9]{1,7} *|\\s{7}")
        private val airport = Regex("[A-Z]{3}")
        private val airline = Regex("(?=.*[A-Z])[A-Z0-9]{2}[A-Z0-9 ]")
        private val flight = Regex(" *0*([1-9][0-9]*)[A-Z ]")
        private val seat = Regex("[0 ]*([1-9][0-9]*)([A-Z])")
        private val sequence = Regex("[0-9 ]{4}[0-9A-Z ]")

        fun parse(raw: String, today: LocalDate, find: (String) -> Airport?): Result = try {
            Result.Read(read(raw, today, find))
        } catch (e: Bad) {
            Result.Failed(e.why, e.detail)
        }

        private fun check(ok: Boolean, field: String) { if (!ok) throw Bad(Why.BadField, field) }

        private fun read(raw: String, today: LocalDate, find: (String) -> Airport?): BoardingPass {
            // Format, number of legs, name (20), e-ticket.
            if (raw.length < 23 || raw[0] != 'M') throw Bad(Why.NotBoardingPass)
            if (raw.length > MAX_LENGTH) throw Bad(Why.BadLength)
            check(raw.all { it in ' '..'~' }, "characters")
            check(raw[1] in '1'..'4', "legs")
            check(name.matches(raw.substring(2, 22)), "name")
            check(raw[22] == 'E' || raw[22] == ' ', "eticket")
            val legs = mutableListOf<Leg>()
            var at = 23
            repeat(raw[1].digitToInt()) {
                if (raw.length - at < LEG + 2) throw Bad(Why.BadLength)
                fun text(from: Int, length: Int) = raw.substring(at + from, at + from + length)
                check(code.matches(text(0, 7)), "pnr")
                val fromCode = text(7, 3)
                val toCode = text(10, 3)
                check(airport.matches(fromCode) && airport.matches(toCode) && fromCode != toCode, "airport")
                val from = find(fromCode) ?: throw Bad(Why.UnknownAirport, fromCode)
                val to = find(toCode) ?: throw Bad(Why.UnknownAirport, toCode)
                check(airline.matches(text(13, 3)), "carrier")
                val digits = flight.matchEntire(text(16, 5))?.groupValues?.get(1)
                check(digits != null, "flight")
                val dayOfYear = text(21, 3).takeIf { t -> t.all { it in '0'..'9' } }?.toInt()
                check(dayOfYear != null && dayOfYear in 1..366, "date")
                check(raw[at + 24] in 'A'..'Z', "compartment")
                val seatText = text(25, 4)
                val sits = seat.matchEntire(seatText)
                check(sits != null || seatText.isBlank() || seatText == "INF ", "seat")
                check(sequence.matches(text(29, 5)), "sequence")
                check(raw[at + 34] == ' ' || raw[at + 34] in 'A'..'Z' || raw[at + 34] in '0'..'9', "status")
                val extra = text(LEG, 2).takeIf { t -> t.all { it in '0'..'9' || it in 'A'..'F' } }?.toInt(16)
                check(extra != null, "size")
                val day = day(dayOfYear!!, today) ?: throw Bad(Why.DateOutOfRange)
                // What follows (details, baggage, the airline's own) is skipped by the length it says it has.
                val next = at + LEG + 2 + extra!!
                if (next > raw.length) throw Bad(Why.BadLength)
                legs += Leg(
                    text(0, 7).trim().ifEmpty { null }, from, to, text(13, 3).trim(), digits!!, day, raw[at + 24],
                    sits?.let { it.groupValues[1] + it.groupValues[2] },
                )
                at = next
            }
            // Only the security block, which starts with "^", may come after the last leg.
            if (at < raw.length && raw[at] != '^') throw Bad(Why.BadLength)
            return BoardingPass(legs, raw[22] == 'E')
        }

        /** The pass prints the day of the year and not the year. Null when no year puts it near today. */
        internal fun day(dayOfYear: Int, today: LocalDate): LocalDate? = (today.year - 1..today.year + 1)
            .filter { dayOfYear <= Year.of(it).length() }.map { LocalDate.ofYearDay(it, dayOfYear) }
            .firstOrNull { it.toEpochDay() - today.toEpochDay() in WINDOW }

        /** The usual meaning of the compartment's letter. Airlines differ, so the person can change it. */
        fun cabin(compartment: Char): String = when (compartment) {
            'F', 'A' -> "First"
            'J', 'C', 'D', 'Z', 'I' -> "Business"
            'W', 'P' -> "Premium economy"
            else -> "Economy"
        }
    }
}
