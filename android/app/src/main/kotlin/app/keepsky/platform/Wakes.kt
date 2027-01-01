package app.keepsky.platform

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as PhoneSettings
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.keepsky.R
import app.keepsky.core.flight.Fmt
import app.keepsky.core.flight.Settings
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.travel.WakePlan
import app.keepsky.core.travel.WhenToLeave
import app.keepsky.ui.nav.Screen
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Wake-up alarms for early flights. They ring on the minute with the phone's own alarm sound, until someone stops them. */
class Wakes(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val manager = NotificationManagerCompat.from(context)
    private val saved = context.getSharedPreferences("keepsky.wakes", Context.MODE_PRIVATE)

    private val exact: Boolean get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    /** An alarm is a notification, so it needs both, and its own kind mustn't be switched off. */
    val allowed: Boolean
        get() = exact && manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    /** Alarms are set on this phone. */
    val any: Boolean get() = !saved.getStringSet(IDS, null).isNullOrEmpty()

    /** The phone's page that allows exact alarms. Null when that isn't what is missing. */
    fun page(): Intent? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || exact) null
        else Intent(PhoneSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))

    /** Makes the phone's alarms match [wakes]: the ones that are gone are taken back, the rest set again. */
    @Synchronized
    fun set(wakes: Map<String, Long>, flights: List<Flight>, settings: Settings) {
        val before = saved.getStringSet(IDS, null).orEmpty()
        (before - wakes.keys).forEach { id ->
            PendingIntent.getBroadcast(context, 0, intent(RING, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)?.let(alarms::cancel)
            manager.cancel(id, NOTE)
        }
        for ((id, at) in wakes) {
            val f = flights.firstOrNull { it.id == id } ?: continue
            if (at > System.currentTimeMillis()) ring(id, at, tr("Flight %@ today", f.number), tr("Time to get up. Leave at %@.", WhenToLeave.leaveTime(WakePlan.leaveAt(f, settings), f)))
        }
        saved.edit().putStringSet(IDS, wakes.keys.toSet()).apply()
    }

    private fun ring(id: String, at: Long, title: String, body: String) {
        if (!exact) return
        val sending = PendingIntent.getBroadcast(
            context, 0, intent(RING, id).putExtra(TITLE, title).putExtra(BODY, body), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // As an alarm clock: the phone wakes up for it whatever it is saving, and shows it beside its own alarms.
        alarms.setAlarmClock(AlarmManager.AlarmClockInfo(at, opening(context, Screen.FlightDetail(id))), sending)
    }

    fun tellMoved(moved: WakePlan.Moved) {
        val zone = ZoneId.systemDefault()
        val f = moved.flight
        val body = if (moved.to > moved.from) tr("Because %@ is delayed.", f.number) else tr("Because %@ now leaves earlier.", f.number)
        show(
            f.id, MOVED,
            NotificationCompat.Builder(context, "reminder").setSmallIcon(R.drawable.ic_notification).setColor(ROUTE)
                .setContentTitle(tr("Wake-up moved to %@", Fmt.time(moved.to, zone))).setContentText(body)
                .setContentIntent(opening(context, Screen.FlightDetail(f.id))).setAutoCancel(true).setSilent(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build(),
        )
    }

    internal fun received(intent: Intent) {
        val id = intent.data?.schemeSpecificPart ?: return
        val title = intent.getStringExtra(TITLE).orEmpty()
        val body = intent.getStringExtra(BODY).orEmpty()
        when (intent.action) {
            RING -> show(id, NOTE, ringing(id, title, body))
            SNOOZE -> {
                manager.cancel(id, NOTE)
                ring(id, System.currentTimeMillis() + SNOOZED.toMillis(), title, body)
            }
            STOP -> manager.cancel(id, NOTE)
        }
    }

    private fun ringing(id: String, title: String, body: String): Notification {
        fun button(action: String) = PendingIntent.getBroadcast(
            context, 0, intent(action, id).putExtra(TITLE, title).putExtra(BODY, body), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification).setColor(ROUTE)
            .setContentTitle(title).setContentText(body)
            .setContentIntent(opening(context, Screen.FlightDetail(id))).setDeleteIntent(button(STOP))
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, tr("Snooze 10 min"), button(SNOOZE)).addAction(0, tr("Stop"), button(STOP))
            .setAutoCancel(true).setTimeoutAfter(RINGS.toMillis())
            // The sound starts over until the notification is gone.
            .build().apply { flags = flags or Notification.FLAG_INSISTENT }
    }

    private fun show(tag: String, id: Int, notification: Notification) {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        manager.notify(tag, id, notification)
    }

    private fun intent(action: String, id: String) = Intent(context, WakeReceiver::class.java).setAction(action).setData(Uri.fromParts("keepsky", id, null))

    companion object {
        private const val CHANNEL = "wake"
        private const val IDS = "ids"
        private const val TITLE = "title"
        private const val BODY = "body"
        private const val RING = "ring"
        private const val SNOOZE = "snooze"
        private const val STOP = "stop"
        internal const val NOTE = 200
        private const val MOVED = 201
        private const val ROUTE = 0xFF1A4CA8.toInt()
        private val SNOOZED: Duration = Duration.ofMinutes(10)
        private val RINGS: Duration = Duration.ofMinutes(10)

        fun channel() = NotificationChannel(CHANNEL, tr("Wake-up alarm"), NotificationManager.IMPORTANCE_HIGH).apply {
            description = tr("Rings before an early flight, for the alarms you set.")
            // As an alarm, so silent mode doesn't keep it quiet.
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 400, 600)
        }
    }
}

class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Wakes(context.applicationContext).received(intent)
}
