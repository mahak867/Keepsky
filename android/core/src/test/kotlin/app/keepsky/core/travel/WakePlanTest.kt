package app.keepsky.core.travel

import app.keepsky.core.flight.Settings
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

class WakePlanTest {
    @Test fun `an alarm is kept with what it says, and rubbish is none`() {
        val all = mapOf("a" to PendingWake(5, false, "Flight BA 117 today", "Leave at 3:26 AM."))
        assertEquals(all, PendingWake.read(PendingWake.write(all)))
        assertEquals(emptyMap<String, PendingWake>(), PendingWake.read("{oops"))
        assertEquals(emptyMap<String, PendingWake>(), PendingWake.read(null))
    }

    private val zone = flight().departure.airport.zone
    /** Leaves London at [hour]:[minute] on 10 March, now being the evening before. */
    private fun leaves(hour: Int, minute: Int = 0) = LocalDate.of(2027, 3, 10).atTime(hour, minute).atZone(zone).toInstant()
    private val now = LocalDate.of(2027, 3, 9).atTime(20, 0).atZone(zone).toInstant()
    private fun early(hour: Int = 6, minute: Int = 30, late: Int = 0) = flight().let { f ->
        val shift = Duration.between(f.departure.scheduled, leaves(hour, minute))
        f.copy(
            departure = f.departure.copy(scheduled = f.departure.scheduled + shift, revised = if (late == 0) null else f.departure.scheduled + shift + min(late)),
            arrival = f.arrival.copy(scheduled = f.arrival.scheduled + shift, revised = null),
        )
    }
    private val s = Settings(bufferInternational = 90)
    private fun clock(hour: Int, minute: Int) = LocalTime.of(hour, minute)
    private fun at(i: java.time.Instant?) = i?.atZone(zone)?.toLocalTime()

    @Test fun offersOneForAnEarlyFlight() {
        // 06:30, 90 minutes at the airport, 45 to get there, 60 to get ready.
        assertEquals(clock(3, 15), at(WakePlan.offer(early(), s, now)))
        assertEquals("your own way there counts", clock(3, 30), at(WakePlan.offer(early(), s.copy(travelMinutes = mapOf("LHR" to 30)), now)))
        assertEquals(clock(3, 45), at(WakePlan.offer(early(), s.copy(getReady = 30), now)))
    }

    @Test fun offersNoneWithoutAReason() {
        assertNull("in the afternoon", WakePlan.offer(early(14), s, now))
        assertNotNull("mid-morning with a long drive", WakePlan.offer(early(10, 0), s.copy(travelMinutes = mapOf("LHR" to 120)), now))
        assertNull("a friend's", WakePlan.offer(early().copy(friendName = "Sam"), s, now))
        assertNull("weeks away", WakePlan.offer(early(), s, now - Duration.ofDays(20)))
        assertNull("its time is past", WakePlan.offer(early(), s, leaves(4)))
    }

    @Test fun movesWithTheFlight() {
        val set = mapOf(early().id to leaves(3, 15).toEpochMilli())
        val kept = WakePlan.settle(listOf(early(late = 10)), s.copy(wakes = set), now)
        assertEquals("ten minutes are not worth it", set, kept.wakes)
        assertTrue(kept.moved.isEmpty())
        val moved = WakePlan.settle(listOf(early(late = 40)), s.copy(wakes = set), now)
        assertEquals(leaves(3, 55).toEpochMilli(), moved.wakes.values.single())
        assertEquals(leaves(3, 15), moved.moved.single().from)
        // So much earlier that the new time is past: in a minute.
        val rush = WakePlan.settle(listOf(early()), s.copy(wakes = mapOf(early().id to leaves(5).toEpochMilli())), leaves(3, 50))
        assertEquals((leaves(3, 50) + min(1)).toEpochMilli(), rush.wakes.values.single())
    }

    @Test fun goesWithTheFlight() {
        val set = mapOf(early().id to leaves(3, 15).toEpochMilli())
        assertTrue(WakePlan.settle(emptyList(), s.copy(wakes = set), now).wakes.isEmpty())
        assertTrue("already left", WakePlan.settle(listOf(early()), s.copy(wakes = set), leaves(9)).wakes.isEmpty())
        assertEquals("one that rang stays as it is", set, WakePlan.settle(listOf(early(late = 120)), s.copy(wakes = set), leaves(3, 20)).wakes)
    }
}
