package app.keepsky.platform

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.keepsky.core.flight.Countdown
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.friends.FriendAlerts
import app.keepsky.core.friends.friendAlerts
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.graph
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

/** Keeps flights current while the app is closed. The phone decides the exact moment, and waits longer on a low battery. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = applicationContext.graph
        graph.checkFlights()
        graph.glance()
        graph.checkActivity()
        // The flight may be closer now, or over. Last, because without anything left to check this ends the worker itself.
        graph.schedule()
        return Result.success()
    }

    companion object {
        private const val NAME = "refresh"
        /** The shortest a phone allows. */
        private val OFTEN: Duration = Duration.ofMinutes(15)
        private val HOURLY: Duration = Duration.ofHours(1)
        val SELDOM: Duration = Duration.ofHours(6)

        /**
         * How often your flights need a look, or null when nothing would come of it. The steps match how often the store
         * looks a flight up. With alerts off only the widgets, a live page and a wake-up alarm need that, and the countdown while its flight is near.
         */
        fun pace(state: FlightsState, now: Instant, widgets: Boolean, pages: Set<String> = emptySet(), followed: Set<String> = emptySet()): Duration? {
            if (!state.source.canLookUp || state.source.isSample) return null
            val s = state.settings
            // A friend's flight is checked for its alerts, or for the widget that was told to follow it. No countdown shows it.
            val friends = state.friendFlights.filter { it.id in followed || s.alertsOn && s.alertFriends && s.friendAlerts(it.friendName) != FriendAlerts.None }.mapNotNull { pace(it, now) }
            val own = state.flights.mapNotNull { f ->
                pace(f, now)?.takeIf { state.settings.alertsOn || widgets || f.id in pages || f.id in s.wakes || it == OFTEN && Countdown.wanted(f, state.settings) }
            }
            return (own + friends).minOrNull()
        }

        private fun pace(flight: Flight, now: Instant): Duration? {
            // As the countdown has it, so there is news for a card that is already up.
            val leaves = minOf(flight.departure.best, flight.departure.scheduled)
            val over = maxOf(flight.arrival.best, flight.arrival.scheduled) + HOURLY
            return when {
                flight.isSample || flight.phase == FlightPhase.Cancelled || now > over -> null
                now >= leaves - Duration.ofHours(4) -> OFTEN
                now >= leaves - Duration.ofHours(30) -> HOURLY
                else -> SELDOM
            }
        }

        fun schedule(context: Context, every: Duration?) {
            val work = WorkManager.getInstance(context)
            if (every == null) {
                work.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<RefreshWorker>(every.toMinutes(), TimeUnit.MINUTES).setConstraints(online).build()
            work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}

/** Sends posts written offline, or left waiting when the app was closed. */
class OutboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when {
        applicationContext.graph.flushOutbox() -> Result.success()
        runAttemptCount < MOST_TRIES -> Result.retry()
        // It stays in the feed, marked as waiting, and goes the next time the app opens.
        else -> Result.failure()
    }

    companion object {
        private const val NAME = "outbox"
        private const val MOST_TRIES = 8

        /** Given a minute's head start, the app itself has usually sent it by then. */
        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<OutboxWorker>().setConstraints(online)
                .setInitialDelay(1, TimeUnit.MINUTES).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }
}
