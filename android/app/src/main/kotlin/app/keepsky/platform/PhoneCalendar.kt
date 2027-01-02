package app.keepsky.platform

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract.Instances
import app.keepsky.core.travel.CalendarText
import app.keepsky.core.travel.SharedText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant

/** The events of the phone's calendars from last month to a year ahead, read once on a tap and not kept. */
internal class PhoneCalendar(private val context: Context) {
    /** Null when the calendar can't be read. */
    suspend fun read(now: Instant): SharedText? = withContext(Dispatchers.IO) {
        runCatching {
            val span = Instances.CONTENT_URI.buildUpon().also {
                ContentUris.appendId(it, (now - Duration.ofDays(30)).toEpochMilli())
                ContentUris.appendId(it, (now + Duration.ofDays(366)).toEpochMilli())
            }.build()
            val columns = arrayOf(Instances.TITLE, Instances.EVENT_LOCATION, Instances.DESCRIPTION, Instances.BEGIN, Instances.END, Instances.ALL_DAY)
            val events = mutableListOf<CalendarText.Event>()
            checkNotNull(context.contentResolver.query(span, columns, "${Instances.VISIBLE} = 1", null, "${Instances.BEGIN} ASC")).use { c ->
                while (c.moveToNext() && events.size < CalendarText.MOST) {
                    events += CalendarText.Event(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getString(2).orEmpty(), Instant.ofEpochMilli(c.getLong(3)), Instant.ofEpochMilli(c.getLong(4)), c.getInt(5) == 1)
                }
            }
            SharedText(CalendarText.of(events))
        }.getOrNull()
    }
}
