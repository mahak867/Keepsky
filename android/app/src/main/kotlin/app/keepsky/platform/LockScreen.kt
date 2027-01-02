package app.keepsky.platform

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.keepsky.R
import app.keepsky.core.flight.CountdownCard
import app.keepsky.core.flight.Tone
import app.keepsky.core.i18n.tr
import app.keepsky.ui.nav.Screen
import java.time.Duration
import java.time.Instant

/**
 * The countdown as a notification that stays on the lock screen. The clock on it is the phone's own, so it ticks without
 * waking the app. On Android 16 it is a Live Update, which also sits in the status bar; before that Keepsky draws it.
 */
class LockScreen(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)
    private val large: Boolean get() = context.resources.configuration.fontScale >= 1.3f

    /** Notifications are allowed, and this kind isn't switched off in the phone's own settings. */
    val allowed: Boolean
        get() = manager.areNotificationsEnabled() && ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun show(card: CountdownCard) {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        manager.notify(CHANNEL, ID, notification(card))
    }

    fun hide() = manager.cancel(CHANNEL, ID)

    /** [live]: in the style of Android 16. */
    fun notification(card: CountdownCard, live: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA): Notification {
        val now = Instant.now()
        val to = card.ticksTo?.takeIf { it > now }
        // The phone takes the card away on this very second, and says so (see GlanceReceiver). Alarms may be ten minutes
        // late, and by then the clock would run below zero.
        val until = to ?: card.endsAt.takeIf { it > now } ?: card.turnsAt
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.light_route))
            .setContentTitle(card.title)
            .setContentText(card.text)
            .setSubText(card.checked)
            .setContentIntent(opening(context, Screen.FlightDetail(card.flightId)))
            .setDeleteIntent(GlanceReceiver.gone(context, card.flightId, until))
            .setTimeoutAfter(maxOf(1_000, Duration.between(now, until).toMillis()))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            // Gate, times and seat, as on the iPhone, and never the booking code. A phone set to hide what is private shows only the clock.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(locked(card, to))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setGroup(CHANNEL)
            .addAction(0, tr("Hide"), GlanceReceiver.hide(context, card.flightId))
        if (card.canCheck) builder.addAction(0, tr("Check for changes"), GlanceReceiver.check(context, card.flightId))
        if (live) live(builder, card, to) else drawn(builder, card, to)
        return builder.build()
    }

    /** No flight, route, gate or seat: anyone can read a locked phone. */
    private fun locked(card: CountdownCard, to: Instant?): Notification = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification).setColor(context.getColor(R.color.light_route))
        .setContentTitle(if (to != null) card.label else tr("Countdown")).setContentText(tr("Unlock your phone to see it."))
        .apply { if (to != null) setWhen(to.toEpochMilli()).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true) else setShowWhen(false) }
        .build()

    /** Needs its title, its text and the phone's own style: a Live Update may not bring its own views. */
    private fun live(builder: NotificationCompat.Builder, card: CountdownCard, to: Instant?) {
        if (to != null) builder.setWhen(to.toEpochMilli()).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
        else builder.setShowWhen(false).setShortCriticalText(card.short ?: card.value)
        val color = context.getColor(tint(card.tone))
        if (card.stage != CountdownCard.Stage.Disrupted) builder.setStyle(
            NotificationCompat.ProgressStyle()
                .addProgressSegment(NotificationCompat.ProgressStyle.Segment(100).setColor(color))
                .setProgress((card.progress * 100).toInt().coerceIn(0, 100))
                .setProgressTrackerIcon(IconCompat.createWithResource(context, R.drawable.plane_route)),
        ) else builder.setStyle(NotificationCompat.BigTextStyle().bigText(card.text))
        builder.setRequestPromotedOngoing(true)
    }

    private fun drawn(builder: NotificationCompat.Builder, card: CountdownCard, to: Instant?) {
        builder.setShowWhen(false).setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(folded(card, to)).setCustomBigContentView(open(card, to))
    }

    fun folded(card: CountdownCard, to: Instant? = card.ticksTo): RemoteViews = RemoteViews(context.packageName, R.layout.countdown_small).apply {
        val way = "${card.from.code} → ${card.to.code}"
        val place = card.facts.firstOrNull()?.text
        // In large letters only one of the two fits, and the gate is what you need.
        words(R.id.title, if (large) place ?: way else listOfNotNull(way, place).joinToString(" · "))
        route(context, R.id.line_box, card.progress, R.layout.widget_line_auto)
        visible(R.id.line_box, card.stage != CountdownCard.Stage.Disrupted)
        // A long sentence has no room here; the opened card has it.
        figure(card, to, label = card.label.takeIf { it.length <= 24 } ?: card.number)
    }

    fun open(card: CountdownCard, to: Instant? = card.ticksTo): RemoteViews = RemoteViews(context.packageName, R.layout.countdown_big).apply {
        for ((ids, end) in listOf(Triple(R.id.from_code, R.id.from_time, R.id.from_was) to card.from, Triple(R.id.to_code, R.id.to_time, R.id.to_was) to card.to)) {
            words(ids.first, end.code)
            words(ids.second, end.time)
            words(ids.third, end.was?.let { tr("was %@", it) })
        }
        route(context, R.id.line_box, card.progress, R.layout.widget_line_auto)
        if (card.tone == Tone.Bad) setViewVisibility(R.id.line_box, View.INVISIBLE)
        val upset = card.stage == CountdownCard.Stage.Disrupted
        val tile = card.facts.firstOrNull()
        visible(R.id.tile, tile != null)
        words(R.id.tile_label, tile?.label)
        words(R.id.tile_value, tile?.value)
        val facts = if (upset) card.text else (listOf(card.number) + card.facts.drop(1).map { it.text }).joinToString(" · ")
        val under = large && !upset
        words(R.id.status, if (upset) card.title else card.status.takeIf { !under })
        setTextColor(R.id.status, context.getColor(tint(card.tone)))
        words(R.id.facts, facts.takeIf { !under })
        words(R.id.below, listOf(card.status, facts).filter { it.isNotEmpty() }.joinToString(" · ").takeIf { under })
        visible(R.id.left, !upset)
        // What is on the tile isn't said twice.
        figure(card, to, card.label, card.value.takeIf { it != tile?.text }.orEmpty())
        if (large) for (id in listOf(R.id.tick, R.id.value)) setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, 21f)
    }

    private fun RemoteViews.figure(card: CountdownCard, to: Instant?, label: String, value: String = card.value) {
        words(R.id.label, label)
        if (to != null) countDown(R.id.tick, to) else visible(R.id.tick, false)
        words(R.id.value, value.takeIf { to == null })
    }

    /** These follow the phone's dark theme, as the ground of a notification does. */
    private fun tint(tone: Tone): Int = when (tone) {
        Tone.Ink -> R.color.w_ink
        Tone.Muted -> R.color.w_muted
        Tone.Route -> R.color.w_route
        Tone.Ok -> R.color.w_ok
        Tone.Warn -> R.color.w_warn
        Tone.Bad -> R.color.w_bad
    }

    companion object {
        /** Never rename it: people's choices in the phone's settings hang on it. */
        const val CHANNEL = "countdown"
        const val ID = 1

        /** Without a sound, but not of the lowest kinds, which many phones keep off the lock screen. */
        fun channel() = NotificationChannel(CHANNEL, tr("Countdown"), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = tr("Your flight on the lock screen: gate, time left and progress. Makes no sound.")
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
    }
}
