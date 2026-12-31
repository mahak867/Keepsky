package app.keepsky.core.travel

import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.flight.airport
import app.keepsky.core.travel.BoardingPass.Why
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

/** Every pass here is made up. */
class BoardingPassTest {
    private val today = LocalDate.of(2026, 8, 1) // day 213
    private val known = setOf("YUL", "FRA", "LHR", "JFK", "SIN")

    private fun header(legs: Int, name: String = "DOE/JANE", eticket: String = "E") = "M$legs${name.padEnd(20)}$eticket"
    private fun leg(
        pnr: String = "ABC123", from: String = "YUL", to: String = "FRA", carrier: String = "AC", flight: String = "0834", day: String = "226", compartment: String = "F",
        seat: String = "001A", seq: String = "0025", status: String = "1", extra: String = "",
    ) = pnr.padEnd(7) + from + to + carrier.padEnd(3) + flight.padEnd(5) + day + compartment + seat + seq.padEnd(5) + status + "%02X".format(extra.length) + extra

    private fun parse(raw: String, on: LocalDate = today) = BoardingPass.parse(raw, on) { c -> if (c in known) airport(c, 0.0, 0.0, "UTC") else null }
    private fun read(raw: String) = (parse(raw) as BoardingPass.Result.Read).pass
    private fun why(raw: String) = (parse(raw) as? BoardingPass.Result.Failed)?.why

    @Test fun oneLeg() {
        val pass = read(header(1) + leg())
        assertTrue(pass.isETicket)
        val l = pass.legs.single()
        assertEquals(listOf("ABC123", "YUL", "FRA", "AC", "834", "AC 834", "1A"), listOf(l.bookingCode, l.from.code, l.to.code, l.carrier, l.flightNumber, l.displayNumber, l.seat))
        assertEquals('F', l.compartment)
        assertEquals(LocalDate.of(2026, 8, 14), l.day)
    }

    @Test fun twoLegsWithMoreInBetween() {
        val pass = read(
            header(2, eticket = " ") + leg(to = "LHR", carrier = "BA", flight = "0092", compartment = "J", seat = "012C", extra = ">60XXXXXXX") +
                leg(from = "LHR", to = "SIN", carrier = "BA", flight = "0011", day = "227", compartment = "J", seat = "034K"),
        )
        assertFalse(pass.isETicket)
        assertEquals(listOf("BA 92", "BA 11"), pass.legs.map { it.displayNumber })
        assertEquals(listOf("12C", "34K"), pass.legs.map { it.seat })
        assertEquals(LocalDate.of(2026, 8, 15), pass.legs[1].day)
    }

    @Test fun seats() {
        assertEquals(listOf("12C", "7F", null, null), listOf("012C", "  7F", "INF ", "    ").map { read(header(1) + leg(seat = it)).legs[0].seat })
        assertEquals(List(3) { Why.BadField }, listOf(" 7F ", "0000", "12-A").map { why(header(1) + leg(seat = it)) })
    }

    @Test fun aSecurityBlockMayFollow() = assertNotNull(read(header(1) + leg(extra = ">60") + "^160MEUCIQDabcdef"))

    @Test fun theNameIsNotKept() = assertFalse("SECRET" in read(header(1, name = "SECRET/PERSON") + leg()).toString())

    @Test fun theYearIsTheOneNearToday() {
        assertEquals(LocalDate.of(2026, 7, 2), BoardingPass.day(183, today))
        assertNull(BoardingPass.day(182, today))
        assertEquals(LocalDate.of(2027, 6, 27), BoardingPass.day(178, today))
        assertNull(BoardingPass.day(179, today))
        assertEquals(LocalDate.of(2027, 1, 5), BoardingPass.day(5, today))
        assertNull("no leap year near", BoardingPass.day(366, today))
        assertEquals(LocalDate.of(2028, 12, 31), BoardingPass.day(366, LocalDate.of(2028, 6, 1)))
    }

    @Test fun refusesDatesThatCanNotBe() =
        assertEquals(listOf(Why.DateOutOfRange, Why.BadField, Why.BadField), listOf("182", "000", "367").map { why(header(1) + leg(day = it)) })

    @Test fun refusesTheWrongLength() {
        val good = header(1) + leg()
        val wrong = listOf(good.dropLast(5), header(2) + leg(), good + "TRAILING", header(1) + leg().take(5), "M".repeat(5_000), good.dropLast(2) + "FF")
        assertEquals(wrong.map { Why.BadLength }, wrong.map(::why))
        assertEquals(Why.BadField, why(good.dropLast(2) + "ZZ"))
    }

    @Test fun refusesAirportsItDoesNotKnow() {
        assertEquals(listOf(Why.UnknownAirport, Why.UnknownAirport), listOf(leg(to = "QQQ"), leg(from = "ZZZ")).map { why(header(1) + it) })
        assertEquals(List(3) { Why.BadField }, listOf(leg(from = "yul"), leg(from = "Y1L"), leg(to = "YUL")).map { why(header(1) + it) })
    }

    @Test fun refusesBadFields() {
        val bad = listOf(
            header(1) + leg(carrier = "12"), header(1) + leg(flight = "0000"), header(1) + leg(flight = "12AB5"), header(1) + leg(compartment = "1"), header(1) + leg(pnr = "AB CD12"),
            header(1, eticket = "X") + leg(), header(1, name = "lower/case") + leg(), header(0) + leg(), header(5) + leg(), header(1) + "é" + leg(), header(1) + "\u0000" + leg(),
        )
        assertEquals(bad.map { Why.BadField }, bad.map(::why))
    }

    @Test fun saysWhenItIsNoPass() {
        val not = listOf("", "not a pass", "https://example.com/ticket?id=1", "M", header(1).dropLast(1))
        assertEquals(not.map { Why.NotBoardingPass }, not.map(::why))
    }

    @Test fun rubbishNeverThrows() {
        val random = Random(7)
        val letters = "M1234 ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789/^>.é\u0000"
        repeat(2_000) { n -> parse((if (n % 2 == 0) "M1" else "") + String(CharArray(random.nextInt(160)) { letters[random.nextInt(letters.length)] })) }
        val good = header(2) + leg(extra = ">6000") + leg(from = "LHR", to = "JFK", carrier = "BA", flight = "0117")
        for (i in good.indices) { parse(good.replaceRange(i, i + 1, "~")); parse(good.take(i)) }
    }

    @Test fun becomesAFlightToLookOver() {
        val raw = header(1) + leg(from = "JFK", to = "LHR", carrier = "BA", flight = "0112")
        val shared = SharedText(raw + "\n")
        assertEquals(SharedText.Kind.BoardingPass, shared.kind)
        val c = Import.read(shared, AirportDatabase.shared.value, today).single()
        assertEquals(listOf("BA 112", "1A", "First", null), listOf(c.number, c.seat, c.cabin, c.notes))
        assertTrue(Import.read(SharedText("garbage"), AirportDatabase.shared.value, today).isEmpty())
    }
}
