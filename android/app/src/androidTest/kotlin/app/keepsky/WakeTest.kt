package app.keepsky

import android.app.NotificationManager
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.keepsky.core.flight.Settings
import app.keepsky.platform.Alerts
import app.keepsky.platform.WakeReceiver
import app.keepsky.platform.Wakes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A wake-up alarm really rings on the minute, can be stopped, and is taken back with its flight. */
@RunWith(AndroidJUnit4::class)
class WakeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val shown get() = context.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.id == Wakes.NOTE }

    @Test
    fun ringsAndStops() {
        shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        shell("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
        val model = (context.applicationContext as KeepskyApp).graph.flights
        model.updateSettings { it.copy(onboarded = true, sampleTrips = true) }
        val flights = runBlocking { withTimeout(30_000) { model.state.first { it.loaded && it.flights.isNotEmpty() } } }.flights
        Alerts(context).makeChannels()
        val wakes = Wakes(context)
        assertTrue("the phone allows it", wakes.allowed)

        val (rings, goes) = flights.take(2)
        val now = System.currentTimeMillis()
        wakes.set(mapOf(rings.id to now + 5_000, goes.id to now + 8_000), flights, Settings())
        wakes.set(mapOf(rings.id to now + 5_000), flights, Settings())
        assertTrue(shown.isEmpty())
        // As after a restart at night, when nothing but the alarms themselves can be read.
        WakeReceiver().onReceive(context, Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED))
        waitUntil(20_000) { shown.isNotEmpty() }
        assertTrue("rings on time", System.currentTimeMillis() - now in 4_500..15_000)
        SystemClock.sleep(6_000)
        assertEquals("the one that was taken back stays quiet", listOf(rings.id), shown.map { it.tag })

        val stop = shown.single().notification.actions.last()
        stop.actionIntent.send()
        waitUntil(10_000) { shown.isEmpty() }
        wakes.set(emptyMap(), flights, Settings())
        assertFalse(wakes.any)
    }

    private fun waitUntil(most: Long, done: () -> Boolean) {
        val until = SystemClock.elapsedRealtime() + most
        while (!done()) {
            assertTrue("nothing happened in $most ms", SystemClock.elapsedRealtime() < until)
            SystemClock.sleep(200)
        }
    }

    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).use { it.readBytes() }
}
