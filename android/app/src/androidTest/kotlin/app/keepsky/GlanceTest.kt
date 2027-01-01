package app.keepsky

import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.keepsky.core.flight.Countdown
import app.keepsky.core.flight.WidgetFaces
import app.keepsky.core.flight.WidgetPick
import app.keepsky.core.model.Flight
import app.keepsky.platform.LockScreen
import app.keepsky.platform.WidgetDrawing
import app.keepsky.platform.WidgetLook
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant

/**
 * What shows of a flight outside the app: the countdown on the lock screen and the widgets, with the sample trips.
 * Nothing but a phone can draw these, so every one leaves a picture in "shots" beside those of SmokeTest, also when
 * something about it is wrong.
 */
@RunWith(AndroidJUnit4::class)
class GlanceTest {
    private val flights get() = app.graph.flights
    private val problems = mutableListOf<String>()

    @Before
    fun sampleTrips() {
        flights.updateSettings { it.copy(onboarded = true, sampleTrips = true) }
        runBlocking { withTimeout(30_000) { flights.state.first { s -> s.loaded && s.flights.any { it.id == BOARDING_SOON } && s.flights.any { it.id == IN_THE_AIR } } } }
    }

    @After
    fun tidy() {
        shell("cmd statusbar collapse")
        flights.setCountdown(BOARDING_SOON, null)
    }

    // The lock screen

    @Test
    fun theCountdownStaysUntilItIsSwipedAway() {
        flights.setCountdown(BOARDING_SOON, true)
        val shown = waitForCard()
        assertNotNull("No countdown came up after asking for one", shown)
        val note = shown!!.notification
        val title = note.extras.getCharSequence("android.title").toString()
        assertTrue("The title says when it boards, not: $title", title.startsWith("Boards about"))
        assertTrue("It has to stay", note.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0)
        assertTrue("The phone takes it away before the clock passes zero", note.timeoutAfter in 1..4 * 3_600_000L)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) assertTrue("Android 16 can make it a Live Update", note.hasPromotableCharacteristics())

        shell("cmd statusbar expand-notifications")
        // A slow emulator first shows the card empty.
        SystemClock.sleep(8_000)
        shot("8-countdown-shade")
        shell("cmd statusbar collapse")
        // Emulators come without a lock screen.
        shell("locksettings set-disabled false")
        shell("input keyevent KEYCODE_SLEEP")
        SystemClock.sleep(1_500)
        shell("input keyevent KEYCODE_WAKEUP")
        SystemClock.sleep(8_000)
        shot("9-countdown-lock-screen")
        shell("wm dismiss-keyguard")

        note.deleteIntent.send()
        assertNull("Swiped away, it has to stay away", waitForCard(gone = true))
        runBlocking { app.graph.glance() }
        assertNull("It came back after being swiped away", card())
    }

    @Test
    fun theCountdownDrawsEveryStage() {
        val lock = LockScreen(app)
        val f = flight(BOARDING_SOON)
        val leaves = f.departure.best
        val moments = listOf("before" to leaves.minusSeconds(7_200), "boarding" to leaves.minusSeconds(1_500), "in-the-air" to leaves.plusSeconds(7_200), "landed" to f.arrival.best.minusSeconds(240))
        for ((name, at) in moments) {
            val card = Countdown.card(f, at)
            // The clock itself runs from now on, so its hour isn't the one of that moment. The words and the line are.
            draw("countdown-$name-folded", 330, 56, wants = null, frame = Color.WHITE) { lock.folded(card) }
            draw("countdown-$name-open", 330, 190, wants = f.arrival.airport.code, frame = Color.WHITE) { lock.open(card) }
        }
        val off = flights.state.value.flights.first { it.number == "ZZ 515" }
        draw("countdown-cancelled-open", 330, 190, wants = "cancelled", frame = Color.WHITE) { lock.open(Countdown.card(off, Instant.now())) }
        report()
    }

    // The widgets

    @Test
    fun theWidgetsFitTheirSizes() {
        val now = Instant.now()
        val all = flights.state.value.flights
        val soon = flight(BOARDING_SOON)
        val air = flight(IN_THE_AIR)
        for ((look, ground) in listOf(WidgetLook.Black to Color.rgb(36, 50, 74), WidgetLook.Light to Color.rgb(200, 212, 226), WidgetLook.Auto to Color.GRAY)) {
            val drawing = WidgetDrawing(app, look)
            val name = look.name.lowercase()
            fun next(what: String, f: Flight, w: Int, h: Int) =
                draw("widget-$what-$name", w, h, wants = f.arrival.airport.code, frame = ground) { drawing.next(WidgetFaces.next(f, now, canLookUp = true), w.toFloat(), h.toFloat()) }
            next("next-2x2", soon, 172, 182)
            next("next-4x2", air, 346, 182)
            if (look == WidgetLook.Auto) continue
            next("next-smallest", soon, 110, 110)
            next("next-low", soon, 250, 110)
            val trip = WidgetFaces.trip(listOf(soon, flight("sample-YY 88")), now)
            if (trip == null) problems += "widget-trip-$name: no trip in the sample flights" else {
                draw("widget-trip-$name", 346, 280, wants = trip.route, frame = ground) { drawing.trip(trip, 346f, 280f) }
                draw("widget-trip-low-$name", 250, 130, wants = trip.route, frame = ground) { drawing.trip(trip, 250f, 130f) }
            }
            val days = WidgetFaces.days(listOf(flight("sample-XX 3")), now)
            if (days == null) problems += "widget-days-$name: no days to count" else for ((w, h) in listOf(172 to 182, 110 to 110, 346 to 182))
                draw("widget-days-${w}x$h-$name", w, h, wants = days.label, frame = ground) { drawing.days(days, h.toFloat()) }
            val print = drawing.newestPrint(flights.state.value, now)
            if (print == null) problems += "widget-print-$name: no print of the sample flights" else draw("widget-print-$name", 172, 220, wants = null, frame = ground) { drawing.print(print) }
            draw("widget-empty-$name", 172, 182, wants = "No upcoming flights", frame = ground) { drawing.empty(WidgetFaces.empty(WidgetPick.Next), 172f, 182f) }
        }
        assertTrue("The sample trips have a next flight", WidgetFaces.flight(flights.state.value, WidgetPick.Next, now) != null)
        report()
    }

    @Test
    fun thePhoneKnowsTheWidgets() {
        val known = AppWidgetManager.getInstance(app).getInstalledProvidersForPackage(app.packageName, null)
        assertEquals(setOf("NextFlightWidget", "NextFlightSmallWidget", "TripWidget", "CountdownWidget", "PrintWidget"), known.map { it.provider.className.substringAfterLast('.') }.toSet())
        for (info in known) {
            val name = info.provider.className.substringAfterLast('.')
            draw("$name-waiting", 172, 182, wants = "Keepsky", frame = Color.GRAY) { RemoteViews(app.packageName, info.initialLayout) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.previewLayout != 0) draw("$name-preview", if (name == "NextFlightSmallWidget" || name == "CountdownWidget") 172 else 346, 200, wants = "Sample", frame = Color.GRAY) { RemoteViews(app.packageName, info.previewLayout) }
        }
        report()
    }

    // Drawing and looking

    /** Inflates the views as a launcher or the lock screen would, keeps a picture, and notes what is wrong with it. Sizes are in dp. */
    private fun draw(name: String, width: Int, height: Int, wants: String?, frame: Int, views: () -> RemoteViews) = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        try {
            val density = app.resources.displayMetrics.density
            val w = (width * density).toInt()
            val h = (height * density).toInt()
            val parent = FrameLayout(app).apply { setBackgroundColor(frame) }
            parent.addView(views().apply(app, parent))
            parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            parent.layout(0, 0, w, h)
            val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            parent.draw(Canvas(picture))
            save(name, picture)

            val texts = texts(parent)
            if (wants != null && texts.none { wants in it.text }) problems += "$name: \"$wants\" is missing among ${texts.map { "${it.text}" }}"
            for (t in texts) {
                val place = Rect(0, 0, t.width, t.height).also { parent.offsetDescendantRectToMyCoords(t, it) }
                if (t.width == 0 || t.height == 0) problems += "$name: no room for \"${t.text}\""
                else if (place.bottom > h || place.right > w || place.top < 0 || place.left < 0) problems += "$name: \"${t.text}\" is cut off at $place in ${w}x$h"
                if (t is Chronometer && t.text.startsWith("−")) problems += "$name: the clock runs below zero, ${t.text}"
            }
        } catch (e: Exception) {
            problems += "$name: $e"
        }
    }

    private fun texts(view: View): List<TextView> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is TextView -> listOf(view).filter { it.text.isNotEmpty() }
        view is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun report() = assertTrue(problems.joinToString("\n", prefix = "Look at these pictures in out/shots:\n"), problems.isEmpty())

    private fun flight(id: String): Flight = flights.state.value.flights.first { it.id == id }

    private fun card(): StatusBarNotification? =
        app.getSystemService(NotificationManager::class.java).activeNotifications.firstOrNull { it.tag == LockScreen.CHANNEL }

    /** The card once it is there, or null once it is [gone]. */
    private fun waitForCard(gone: Boolean = false): StatusBarNotification? {
        val giveUp = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < giveUp && (card() == null) != gone) SystemClock.sleep(200)
        return card()
    }

    private fun shot(name: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { save(name, it) }
    }

    private fun save(name: String, picture: Bitmap) {
        val folder = File(app.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shell(command: String) {
        val answer = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(answer).use { it.readBytes() }
    }

    private companion object {
        const val IN_THE_AIR = "sample-XX 12"
        /** Leaves in a bit over an hour, so its countdown is due. */
        const val BOARDING_SOON = "sample-YY 431"
        val app: KeepskyApp get() = (InstrumentationRegistry.getInstrumentation().targetContext as Context).applicationContext as KeepskyApp
    }
}
