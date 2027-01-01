package app.keepsky.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.keepsky.core.flight.Countdown
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.flight.WidgetFaces
import java.time.Duration
import java.time.Instant

/** What shows of your flights outside the app: the countdown on the lock screen and the widgets, and when to draw them again. */
class Glance(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val lockScreen = LockScreen(context)
    private val widgets = Widgets(context)

    val hasWidgets: Boolean get() = widgets.any
    val followed: Set<String> get() = widgets.followed()

    @Synchronized
    fun show(state: FlightsState) {
        // A moment ahead, so what is about to change is drawn as it will be and not twice.
        val now = Instant.now() + Duration.ofSeconds(1)
        val allowed = lockScreen.allowed
        val card = if (allowed) Countdown.pick(state.flights, state.settings, now)?.let { Countdown.card(it, now, canLookUp = state.source.canLookUp) } else null
        if (card != null) lockScreen.show(card) else lockScreen.hide()
        val placed = widgets.any
        if (placed) widgets.draw(state, now)

        val turn = if (allowed) listOfNotNull(card?.turnsAt, Countdown.nextStart(state.flights, state.settings, now)).minOrNull() else null
        val touch = listOfNotNull(card?.movesAt, if (placed) WidgetFaces.nextChange(state.flights + followed.let { ids -> state.friendFlights.filter { it.id in ids } }, now) else null).minOrNull()
        val turning = GlanceReceiver.turn(context)
        val touching = GlanceReceiver.touch(context)
        // The lock screen is read while the phone sleeps, so the words on it are worth waking for. A line that moves on isn't.
        if (turn == null) alarms.cancel(turning) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, turn.toEpochMilli(), turning)
        if (touch == null) alarms.cancel(touching) else alarms.setWindow(AlarmManager.RTC, touch.toEpochMilli(), WidgetFaces.LAST_MINUTES.toMillis(), touching)
    }
}

/** An alarm for [Glance], or something done to the countdown or a widget without opening the app. */
class GlanceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val flight = intent.getStringExtra(FLIGHT)
        when (intent.action) {
            TURN -> work(context) {
                it.glance()
                // The flight is near now, or over: how often to ask for news changes with that.
                it.schedule()
            }
            TOUCH -> work(context) { it.glance() }
            // Swiped away, unless the phone took it away on time to have the next words drawn.
            GONE -> work(context) {
                val swiped = System.currentTimeMillis() < intent.getLongExtra(UNTIL, 0) - 1_000
                if (swiped && flight != null) it.hideCountdown(flight)
                it.glance()
            }
            HIDE -> work(context) {
                if (flight != null) it.hideCountdown(flight)
                it.glance()
            }
            CHECK -> work(context) {
                if (flight != null) it.checkFlight(flight)
                it.glance()
            }
        }
    }

    companion object {
        private const val TURN = "app.keepsky.TURN"
        private const val TOUCH = "app.keepsky.TOUCH"
        private const val GONE = "app.keepsky.GONE"
        private const val HIDE = "app.keepsky.HIDE"
        private const val CHECK = "app.keepsky.CHECK"
        private const val FLIGHT = "flight"
        private const val UNTIL = "until"

        fun turn(context: Context) = sending(context, TURN)
        fun touch(context: Context) = sending(context, TOUCH)
        fun gone(context: Context, flight: String, until: Instant) = sending(context, GONE, flight) { putExtra(UNTIL, until.toEpochMilli()) }
        fun hide(context: Context, flight: String) = sending(context, HIDE, flight)
        fun check(context: Context, flight: String) = sending(context, CHECK, flight)

        private fun sending(context: Context, action: String, flight: String? = null, more: Intent.() -> Unit = {}): PendingIntent {
            val intent = Intent(context, GlanceReceiver::class.java).setAction(action)
            // Android tells pending intents apart by their address, not by their extras.
            if (flight != null) intent.setData(Uri.fromParts("keepsky", flight, null)).putExtra(FLIGHT, flight)
            return PendingIntent.getBroadcast(context, 0, intent.apply(more), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}
