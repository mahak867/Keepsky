package app.keepsky.core.travel

import app.keepsky.core.flight.AlertPolicy
import app.keepsky.core.flight.BOS
import app.keepsky.core.flight.DEL
import app.keepsky.core.flight.JFK
import app.keepsky.core.flight.LHR
import app.keepsky.core.flight.Settings
import app.keepsky.core.flight.T0
import app.keepsky.core.flight.at
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import app.keepsky.core.flight.min
import app.keepsky.core.model.AlertLevel
import app.keepsky.core.model.FlightSource
import app.keepsky.core.model.KeepskyJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class WhenToLeaveTest {
    private val typed = Settings(travelMinutes = mapOf("LHR" to 45, "JFK" to 60))
    private val abroad = flight()
    private val home = flight(from = JFK, to = BOS)

    @Test fun nothingIsWorkedOutUntilYouSayHowLongItTakes() {
        assertNull(WhenToLeave.plan(abroad, Settings()))
        assertNull(WhenToLeave.plan(flight(from = DEL), typed))
    }

    @Test fun usesYourAirportBuffer() {
        assertEquals(T0 - min(150 + 45), WhenToLeave.plan(abroad, typed)?.leaveAt)
        assertEquals(T0 - min(90 + 60), WhenToLeave.plan(home, typed)?.leaveAt)
        assertEquals(T0 - min(120 + 45), WhenToLeave.plan(abroad, typed.copy(bufferInternational = 120))?.leaveAt)
        assertEquals("a delay moves it", T0 + min(40 - 195), WhenToLeave.plan(flight(delay = 40), typed)?.leaveAt)
    }

    @Test fun aRoutineTakesThePlaceOfTheBuffers() {
        assertEquals(60, AirportRoutine().total)
        assertEquals(T0 - min(60 + 45), WhenToLeave.plan(abroad, typed.copy(useRoutine = true))?.leaveAt)
    }

    @Test fun readsWhatPeopleType() {
        assertEquals(listOf(45, 45, 90, 90, 60), listOf("45", " 45 min", "1:30", "1h 30", "1h").map(WhenToLeave::minutes))
        assertEquals(List(6) { null }, listOf("", "soon", "0", "9999", "1:75", "45 50").map(WhenToLeave::minutes))
        assertNull(WhenToLeave.minutes("99999999999999999999"))
    }

    @Test fun theTimeIsTheAirportsAndSaysSoWhenYouAreElsewhere() {
        val plan = WhenToLeave.plan(home, typed)!!
        val there = WhenToLeave.leaveTime(plan.leaveAt, home, JFK.zone)
        assertTrue(WhenToLeave.leaveTime(plan.leaveAt, home, ZoneOffset.UTC).startsWith("$there "))
        val text = WhenToLeave.sentence(plan)
        assertTrue(text, "1h 00m" in text && "1h 30m" in text)
    }

    @Test fun rushHourIsOnWeekdaysWhereYouSetOff() {
        val friday = at("2026-12-18T14:00:00Z")
        assertTrue(WhenToLeave.isRushHour(friday, JFK.zone))
        assertFalse(WhenToLeave.isRushHour(friday, ZoneOffset.UTC))
        assertFalse(WhenToLeave.isRushHour(at("2026-12-26T14:00:00Z"), JFK.zone))
    }

    @Test fun remindsYouTwentyMinutesBeforeAndWhenItIsTime() {
        val leave = T0 - min(195)
        fun ids(s: Settings, f: app.keepsky.core.model.Flight = abroad) = AlertPolicy.reminders(f, s, T0 - hours(30), LHR.zone).filter { "leave" in it.id }
        val both = ids(typed)
        assertEquals(listOf(leave - min(20) to leave, leave to leave + min(20)), both.map { it.at to it.until })
        assertTrue(both[0].title, both[0].title.startsWith("Leave by "))
        assertEquals("Time to leave for LHR", both[1].title)
        assertTrue(ids(typed.copy(leaveReminder = false)).isEmpty())
        assertTrue(ids(Settings()).isEmpty())
        assertTrue(ids(typed, abroad.copy(alerts = AlertLevel.Important)).isEmpty())
        assertTrue(ids(typed, abroad.copy(source = FlightSource.Sample)).isEmpty())
    }

    @Test fun settingsSavedByAnOlderVersionStillLoad() {
        val s = KeepskyJson.decodeFromString<Settings>("""{"useMiles":true,"routine":{"parking":5}}""")
        assertEquals(AirportRoutine(parking = 5), s.routine)
        assertEquals(90 to 150, s.bufferDomestic to s.bufferInternational)
        assertTrue(s.leaveReminder && s.travelMinutes.isEmpty())
    }
}
