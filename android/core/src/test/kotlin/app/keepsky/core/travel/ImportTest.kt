package app.keepsky.core.travel

import java.time.Instant
import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.flight.at
import app.keepsky.core.flight.flight
import app.keepsky.core.model.FlightSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.random.Random

class ImportTest {
    private val today = LocalDate.of(2026, 12, 1)
    private val airports = AirportDatabase.shared.value
    private val parser = ImportParser(airports, today, Locale.UK)
    private fun ImportCandidate.route() = "$number ${from?.iata}-${to?.iata} $day"

    // Pasted text

    @Test fun readsAConfirmation() {
        val c = parser.text("Your flight BA 117 from LHR to JFK, seat 23A. Booking reference QX7Y2Z").single()
        assertEquals("BA 117 LHR-JFK null", c.route())
        assertEquals("23A" to "QX7Y2Z", c.seat to c.bookingCode)
    }

    @Test fun ignoresWordsThatAreAlsoAirportCodes() =
        assertEquals(listOf("AI 101 BLR-DEL null"), parser.text("But set an alarm: flight AI 101 BLR to DEL").map { it.route() })

    @Test fun readsAnItineraryLegByLeg() {
        val mail = """
            Booking confirmation: K4TQ9Z
            Total INR 48,200

            BA 118   BLR to LHR
            Sun 14 Mar 2027, 07:35
            Terminal 2

            BA 117   LHR to JFK
            Departs 14 March 2027 at 4:25 PM
            Seat 31K

            Need help? Call us on 0800 123 456 before 12 Mar 10:00.
        """.trimIndent()
        val found = parser.text(mail)
        assertEquals(listOf("BA 118 BLR-LHR 2027-03-14", "BA 117 LHR-JFK 2027-03-14"), found.map { it.route() })
        assertEquals(listOf(at("2027-03-14T02:05:00Z"), at("2027-03-14T16:25:00Z")), found.map { it.departs })
        assertEquals(setOf("K4TQ9Z"), found.map { it.bookingCode }.toSet())
        assertEquals("31K", found[1].seat)
    }

    /** The words that tools/update_proof.py shares with the app on an emulator. */
    @Test fun theTimeYouLandIsReadToo() {
        fun lands(text: String) = parser.text(text).single().let { c -> c.arrives?.atZone(c.to!!.zone)?.toLocalDateTime()?.toString() }
        assertEquals("2027-03-14T14:20", lands("BA 117 LHR to JFK Sun 14 Mar 2027, 11:25 Arrives 14:20"))
        assertEquals("the next day, which mails often leave out", "2027-03-22T06:10", lands("BA 178 JFK to LHR Sun 21 Mar 2027, 18:30\nArrival: 06:10"))
        assertEquals("nobody flies there in no time", null, lands("BA 117 LHR to JFK Sun 14 Mar 2027, 11:25 Arrives 06:00"))
        assertEquals(null, lands("BA 117 LHR to JFK Sun 14 Mar 2027, 11:25"))
    }

    @Test fun oneLineEachIsEnough() = assertEquals(
        listOf("BA 117 LHR-JFK 2027-03-14", "BA 178 JFK-LHR 2027-03-21"),
        parser.text("BA 117 LHR to JFK Sun 14 Mar 2027, 11:25 Arrives 14:20\nBA 178 JFK to LHR Sun 21 Mar 2027, 08:00 Arrives 19:55").map { it.route() },
    )

    /** The phone's own calendar goes through the same reader as a calendar file. */
    @Test fun eventsOfThePhonesCalendarAreRead() {
        val leaves = Instant.parse("2027-03-14T11:25:00Z")
        val text = CalendarText.of(listOf(
            CalendarText.Event("Flight to New York (BA 117)", "London; Heathrow, T5", "LHR to JFK\r\nBooking reference: ABC123", leaves, leaves.plusSeconds(8 * 3600), false),
            CalendarText.Event("AI 2805 BLR DEL", "", "", Instant.parse("2027-04-03T00:00:00Z"), Instant.parse("2027-04-04T00:00:00Z"), true),
            CalendarText.Event("Dentist\nEND:VEVENT\nSUMMARY:XX 99 LHR JFK", "", "", leaves, leaves, false),
            CalendarText.Event("Lunch at 10", "", "", leaves, leaves, false),
        ))
        assertEquals(SharedText.Kind.Calendar, SharedText(text).kind)
        val found = parser.calendar(text)
        assertEquals(listOf("BA 117 LHR-JFK 2027-03-14", "AI 2805 BLR-DEL 2027-04-03"), found.take(2).map { it.route() })
        assertEquals(leaves, found[0].departs)
        assertNull("a whole day has no time", found[1].departs)
        assertEquals("ABC123", found[0].bookingCode)
    }

    @Test fun flightsUnderEachOtherDoNotTradeDetails() {
        val under = parser.text("BA 117   LHR to JFK\nMon 15 March 2027\nSeat 31K\n\nFlight UA 841 departs SFO on 2 April 2027\nAI 2805 BLR DEL 3 Dec 2026 06:10")
        assertEquals(listOf("BA 117 LHR-JFK 2027-03-15", "UA 841 SFO-null 2027-04-02", "AI 2805 BLR-DEL 2026-12-03"), under.map { it.route() })
        assertEquals(listOf("31K", null, null), under.map { it.seat })
        val over = parser.text("BLR to LHR\nBA 118 on 14 Mar 2027\nLHR to JFK\nBA 117 on 15 Mar 2027")
        assertEquals(listOf("BA 118 BLR-LHR 2027-03-14", "BA 117 LHR-JFK 2027-03-15"), over.map { it.route() })
        val spread = parser.text("Flight 6E 2131\nFrom: Bengaluru (BLR)\nTo: Delhi (DEL)")
        assertEquals("6E 2131 BLR-DEL null", spread.single().route())
    }

    @Test fun aDateOrAWordBeforeANumberIsNoFlight() {
        assertTrue(parser.text("LHR to JFK on MAR 14, at 10 or by 5, seat 12, ROW 12").isEmpty())
        assertTrue(parser.text("Meet at 10, LHR JFK").isEmpty())
        assertEquals("AT 910 CMN-JFK null", parser.text("AT 910 CMN JFK").single().route())
        assertEquals("AT 910 CMN-JFK null", parser.text("your trip: at910 cmn - jfk").single().route())
    }

    @Test fun anAirportInBracketsCounts() = assertEquals("UA 5 SAT-ORD null", parser.text("UA 5 San Antonio (SAT) to Chicago (ORD)").single().route())

    @Test fun aNumberWithoutARouteNeedsTheWordFlight() {
        assertEquals("UA 841 SFO-null null", parser.text("Flight UA 841 departs SFO").single().route())
        assertTrue(parser.text("Model UA 841 in blue").isEmpty())
    }

    // Dates

    @Test fun findsTheWaysPeopleWriteDates() {
        val finder = DateFinder(today, Locale.UK)
        val day = LocalDate.of(2027, 3, 14)
        for (t in listOf("2027-03-14", "14 Mar 2027", "14th of March, 2027", "March 14, 2027", "Sun 14 Mar", "14MAR27", "14-Mar-27", "14/03/2027", "14.03.27", "3/14/2027", "Mar. 14")) assertEquals(t, day, finder.first(t)?.day)
        assertEquals(LocalDate.of(2027, 3, 4), DateFinder(today, Locale.US).first("3/4/2027")?.day)
        assertEquals(LocalDate.of(2027, 4, 3), finder.first("3/4/2027")?.day)
        assertEquals("just gone, not next year", LocalDate.of(2026, 11, 20), finder.first("20 Nov")?.day)
        assertEquals("a time is no year", LocalDate.of(2027, 3, 14) to LocalTime.of(9, 30), finder.first("14 Mar 09:30")?.let { it.day to it.time })
        for (t in listOf("2027-02-30", "31 Feb 2027", "tomorrow", "1.2.3.4", "99/99/2027", "+44 20 7946 0958")) assertNull(t, finder.first(t))
        assertEquals(LocalDate.of(2027, 3, 14), DateFinder(today, Locale.FRANCE).first("14 mars 2027")?.day)
    }

    @Test fun readsTimes() {
        assertEquals(LocalTime.of(20, 25), DateFinder.timeIn("8:25 PM"))
        assertEquals(listOf(LocalTime.of(8, 25), LocalTime.of(8, 25), LocalTime.of(0, 5)), listOf("08:25:00", "0825", "12:05 am").map(DateFinder::timeIn))
        for (t in listOf("25:10", "9", "12:60", "noon", "13:00 pm", "")) assertNull(t, DateFinder.timeIn(t))
    }

    // Logbooks

    private val logbook = """
        Date,Flight number,From,To,Dep time,Arr time
        2025-03-14,BA 117,LHR,JFK,08:25,11:20
        2025-03-20,BA 112,JFK,LHR,18:30,06:35
        2025-03-22,BA 117,LHR,JFK,08:25,11:20
    """.trimIndent()

    @Test fun logbookTimesAreEachAirportsOwn() {
        val rows = parser.csv(logbook)
        assertEquals(listOf("BA 117", "BA 112", "BA 117"), rows.map { it.number })
        assertEquals(listOf(at("2025-03-14T08:25:00Z"), at("2025-03-20T22:30:00Z"), at("2025-03-22T08:25:00Z")), rows.map { it.departs })
        assertEquals("New York is on summer time already", at("2025-03-14T15:20:00Z"), rows[0].arrives)
        assertEquals("the next morning", at("2025-03-21T06:35:00Z"), rows[1].arrives)
    }

    @Test fun readsOtherAppsColumns() {
        val fr24 = "Your flights\nDate;Flight number;From;To;Dep time;Arr time;Duration;Airline;Aircraft;Registration;Seat number;Seat type;Flight class;Flight reason;Note\n" +
            "14/03/2025;BA117;London / Heathrow (LHR/EGLL);New York / John F. Kennedy (JFK/KJFK);08:25:00;11:20:00;07:55:00;British Airways (BA/BAW);Boeing 777-200 (B772);G-VIIA;23A;1;1;1;\"Window; quiet\""
        val c = parser.csv(fr24).single()
        assertEquals("BA 117 LHR-JFK 2025-03-14", c.route())
        assertEquals(listOf("Economy", "23A", "G-VIIA", "Window; quiet", "Boeing 777-200 (B772)"), listOf(c.cabin, c.seat, c.registration, c.notes, c.aircraft))
        val openFlights = "Date,From,To,Flight_Number,Airline,Distance,Duration,Seat,Seat_Type,Class,Reason,Plane,Registration,Trip,Note,From_OID,To_OID,Airline_OID,Plane_OID\n2019-05-02 09:15:00,BLR,DEL,6E2131,IndiGo,1740,02:45,12C,A,Y,L,A320,,,,2997,3093,,"
        assertEquals("6E 2131 BLR-DEL 2019-05-02", parser.csv(openFlights).single().route())
    }

    @Test fun oneDatePastTheTwelfthSaysHowAllAreWritten() {
        fun days(vararg d: String) = parser.csv("Date,From,To\n" + d.joinToString("\n") { "$it,LHR,JFK" }).map { it.day.toString() }
        assertEquals(listOf("2025-04-03", "2025-03-14"), days("4/3/2025", "3/14/2025"))
        assertEquals(listOf("2025-03-04", "2025-03-14"), days("4/3/2025", "14/3/2025"))
    }

    @Test fun withoutSuchADateTheCountryDecides() {
        val file = "Date,From,To\n3/4/2025,LHR,JFK"
        assertEquals("2025-04-03", parser.csv(file).single().day.toString())
        assertEquals("2025-03-04", ImportParser(airports, today, Locale.US).csv(file).single().day.toString())
    }

    @Test fun flightsWithoutANumberAreToldApartByWhereTheyGo() {
        val two = parser.csv("From,To,Date\nLHR,JFK,2020-01-02\nLHR,DEL,2020-01-02\nLHR,JFK,2020-01-02")
        assertEquals(listOf(true, false), listOf(Import.key(two[0]) == Import.key(two[2]), Import.key(two[0]) == Import.key(two[1])))
    }

    @Test fun readsBackWhatItWrote() {
        val f = flight().copy(seat = "12A", cabin = "Economy", notes = "=a, \"b\"\nc")
        val c = parser.csv(FlightCsv.export(listOf(f))).single()
        assertEquals(listOf<Any?>("BA 117", f.departure.best, f.arrival.best, "12A", "'=a, \"b\"\nc"), listOf(c.number, c.departs, c.arrives, c.seat, c.notes))
        val back = Import.flight(c)!!
        assertEquals("LHR-JFK" to FlightSource.Manual, back.routeKey to back.source)
        assertEquals("CSV import", back.sourceName)
    }

    @Test fun aFileWithoutTheRightColumnsGivesNothing() {
        assertTrue(parser.csv("Name,Age\nSam,3").isEmpty())
        assertTrue(parser.csv("").isEmpty())
        assertTrue(parser.csv("From,To\nnowhere,JFK\nLHR").isEmpty())
        assertEquals(ImportCandidate.NO_NUMBER, parser.csv("From,To,Date\nLHR,JFK,2020-01-02").single().number)
    }

    // Calendars

    private fun calendar(vararg lines: String) = parser.calendar((listOf("BEGIN:VCALENDAR", "BEGIN:VEVENT") + lines + listOf("END:VEVENT", "END:VCALENDAR")).joinToString("\r\n"))

    @Test fun readsACalendarFile() {
        val c = calendar("SUMMARY:UA841 SFO to NRT", "DTSTART:20270314T173000Z", "DTEND:20270315T043000Z").single()
        assertEquals("UA 841 SFO-NRT 2027-03-14", c.route())
        assertEquals(at("2027-03-14T17:30:00Z") to at("2027-03-15T04:30:00Z"), c.departs to c.arrives)
        val zoned = calendar("SUMMARY:Flight to New York", "DESCRIPTION:Flight BA 117\\, LHR to JFK\\nSeat 2", " 3A", "DTSTART;TZID=\"Europe/London\":20270614T082500").single()
        assertEquals("BA 117 LHR-JFK 2027-06-14", zoned.route())
        assertEquals("a folded line is one line", "23A", zoned.seat)
        assertEquals(at("2027-06-14T07:25:00Z"), zoned.departs)
    }

    @Test fun readsTheZonesOutlookNames() {
        fun at(zone: String) = calendar("SUMMARY:BA 117 LHR to JFK", "DTSTART;TZID=$zone:20270614T135500").single()
        assertEquals(java.time.Instant.parse("2027-06-14T08:25:00Z"), at("India Standard Time").departs)
        assertEquals(java.time.Instant.parse("2027-06-14T12:55:00Z"), at("/citadel.org/20210210_1/Europe/London").departs)
        val nobodyKnows = at("Customized Time Zone 2")
        assertNull(nobodyKnows.departs)
        assertEquals(LocalDate.of(2027, 6, 14), nobodyKnows.day)
    }

    @Test fun aWholeDaySaysNothingAboutTheTime() {
        val c = calendar("SUMMARY:BA 117 LHR-JFK", "DTSTART;VALUE=DATE:20270314").single()
        assertEquals("BA 117 LHR-JFK 2027-03-14", c.route())
        assertNull(c.departs)
    }

    @Test fun skipsCancelledAndRepeatedEvents() {
        assertTrue(calendar("SUMMARY:BA 117 LHR-JFK", "STATUS:CANCELLED", "DTSTART:20270314T082500Z").isEmpty())
        val event = "BEGIN:VEVENT\nSUMMARY:BA 117 LHR JFK\nDTSTART:20270314T082500Z\nEND:VEVENT\n"
        assertEquals(1, parser.calendar("BEGIN:VCALENDAR\n$event$event").size)
        assertTrue(calendar("SUMMARY:Dentist", "DTSTART:20270314T082500Z").isEmpty())
    }

    // What came in

    @Test fun tellsWhatKindOfTextItIs() {
        assertEquals(SharedText.Kind.Calendar, SharedText("\uFEFFBEGIN:VCALENDAR\n", "trip.txt").kind)
        assertEquals(SharedText.Kind.Csv, SharedText(logbook, "Flights.CSV").kind)
        assertEquals(SharedText.Kind.Csv, SharedText(logbook, null, "text/comma-separated-values").kind)
        assertEquals(SharedText.Kind.Text, SharedText("Hello", "mail.eml", "text/plain").kind)
        assertEquals("a list saved as text", 3, Import.read(SharedText(logbook.replace("BA 1", "ZZ 1"), "log.txt"), airports, today).size)
    }

    @Test fun decodesOldFilesAndRefusesOthers() {
        assertEquals("Zürich", SharedText.decode("Zürich".toByteArray(Charsets.ISO_8859_1)))
        assertEquals("Zürich", SharedText.decode("Zürich".toByteArray()))
        assertEquals("Zürich", SharedText.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Zürich".toByteArray(Charsets.UTF_16LE)))
        assertNull(SharedText.decode(byteArrayOf(0x50, 0x4B, 0, 0, 1)))
    }

    @Test fun rubbishNeverThrows() {
        val random = Random(3)
        val pieces = listOf("BA 117", "LHR", "JFK", "14 Mar", "\n", ",", ";", "\"", "From,To,Date,Flight", "BEGIN:VCALENDAR", "BEGIN:VEVENT", "END:VEVENT", "DTSTART:", "20270314T0", ":", "SUMMARY:", "99/99/99", "(", ")", "\u0000", "é", " ", "8:99 pm", "M1DOE")
        repeat(3_000) { n ->
            val text = (0..random.nextInt(24)).joinToString("") { pieces[random.nextInt(pieces.size)] }
            Import.read(SharedText(text, if (n % 3 == 0) "a.csv" else null), airports, today).forEach { Import.state(it, today, n % 2 == 0); Import.flight(it) }
            parser.calendar("BEGIN:VEVENT\n$text\nEND:VEVENT")
            parser.csv("From,To,Date,Time\n$text")
        }
    }

    @Test fun aHugeTextIsCutNotChewed() {
        val started = System.nanoTime()
        assertTrue(Import.read(SharedText("BA 117 LHR JFK ".repeat(400_000)), airports, today).size <= ImportParser.MAX_FLIGHTS)
        assertEquals(ImportParser.MAX_FLIGHTS, parser.csv("From,To,Date\n" + "LHR,JFK,2020-01-02\n".repeat(20_000)).size)
        assertTrue("took ${(System.nanoTime() - started) / 1_000_000} ms", System.nanoTime() - started < 20_000_000_000)
    }

    // What can be done with it

    @Test(timeout = 20_000) fun aWallOfFlightNumbersIsReadInTime() {
        assertTrue(parser.text("BA 117\n".repeat(28_000)).size <= 1)
        assertTrue(parser.csv("From,To" + ",".repeat(2_000_000)).isEmpty())
    }

    @Test fun saysWhatIsMissing() {
        val lhr = airports.airport("LHR")
        val jfk = airports.airport("JFK")
        val whole = ImportCandidate("BA 117", today.plusDays(5), lhr, jfk, departs = at("2026-12-06T08:25:00Z"))
        fun state(c: ImportCandidate, look: Boolean = false) = Import.state(c, today, look)
        assertEquals(Import.State.Ready, state(whole))
        assertEquals("live times are better", Import.State.LookUp, state(whole, look = true))
        assertEquals(Import.State.NeedsTime, state(whole.copy(departs = null)))
        assertEquals("the past needs no time", Import.State.Ready, state(whole.copy(departs = null, day = today.minusDays(40))))
        assertEquals(Import.State.Incomplete, state(whole.copy(to = null)))
        assertEquals(Import.State.LookUp, state(whole.copy(to = null), look = true))
        assertEquals(Import.State.Incomplete, state(whole.copy(day = null, departs = null), look = true))
        assertEquals("a logbook is not looked up", Import.State.Ready, state(whole.copy(day = today.minusDays(40), source = ImportCandidate.Source.Csv), look = true))
        assertEquals(at("2026-12-06T09:05:00Z"), Import.withTime(whole.copy(departs = null), LocalTime.of(9, 5)).departs)
    }

    @Test fun aFlightWithoutATimeStaysOnItsDay() {
        val c = ImportCandidate("BA 117", LocalDate.of(2020, 1, 2), airports.airport("LHR"), airports.airport("JFK"), seat = "1A")
        val f = Import.flight(c)
        assertNotNull(f)
        assertEquals(at("2020-01-02T12:00:00Z"), f!!.departure.scheduled)
        assertEquals("British Airways" to "1A", f.airlineName to f.seat)
        assertTrue(f.arrival.scheduled > f.departure.scheduled)
        assertNull(Import.flight(c.copy(to = c.from)))
        assertFalse(f.isSample)
    }
}
