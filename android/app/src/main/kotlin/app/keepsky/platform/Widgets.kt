package app.keepsky.platform

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import androidx.core.os.BundleCompat
import app.keepsky.R
import app.keepsky.core.flight.EmptyFace
import app.keepsky.core.flight.FlightPick
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.flight.WidgetFaces
import app.keepsky.core.flight.WidgetPick
import app.keepsky.core.i18n.tr
import app.keepsky.graph
import app.keepsky.ui.nav.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant

/** The widgets on the home screen: which there are, what each follows, and drawing them all again. */
class Widgets(private val context: Context) {
    private val manager = AppWidgetManager.getInstance(context)
    private val saved = context.getSharedPreferences("keepsky.widgets", Context.MODE_PRIVATE)

    private fun ids(kind: Class<out KeepskyWidget>): IntArray = manager.getAppWidgetIds(ComponentName(context, kind)) ?: IntArray(0)

    val any: Boolean get() = KINDS.any { ids(it).isNotEmpty() }

    fun isNextFlight(id: Int): Boolean = NEXT.any { id in ids(it) }

    fun pick(id: Int): WidgetPick = saved.getString("$id", null)?.let(WidgetPick::One) ?: WidgetPick.Next

    /** The flights picked by hand for a widget that is on the home screen. */
    fun followed(): Set<String> = NEXT.flatMap { ids(it).toList() }.mapNotNullTo(HashSet()) { (pick(it) as? WidgetPick.One)?.flightId }

    fun setPick(id: Int, pick: WidgetPick) = saved.edit().putString("$id", (pick as? WidgetPick.One)?.flightId).apply()

    fun forget(ids: IntArray) = saved.edit().apply { ids.forEach { remove("$it") } }.apply()

    fun draw(state: FlightsState, now: Instant) {
        val drawing = WidgetDrawing(context, WidgetLook.of(state.settings.appearance))
        for (id in NEXT.flatMap { ids(it).toList() }) update(id) { width, height -> next(drawing, id, state, now, width, height) }
        for (id in ids(CountdownWidget::class.java)) update(id) { width, height -> days(drawing, state, now, width, height) }
        val print = if (ids(PrintWidget::class.java).isEmpty()) null else drawing.newestPrint(state, now)
        for (id in ids(PrintWidget::class.java)) update(id) { width, height -> print(drawing, print, width, height) }
        for (id in ids(TripWidget::class.java)) update(id) { width, height -> trip(drawing, state, now, width, height) }
    }

    private fun days(drawing: WidgetDrawing, state: FlightsState, now: Instant, width: Float, height: Float): RemoteViews {
        WidgetFaces.days(state.flights, now)?.let { face ->
            return drawing.days(face, height).apply { setOnClickPendingIntent(android.R.id.background, opening(context, Screen.FlightDetail(face.flightId))) }
        }
        val flight = FlightPick.featured(state.flights, now) ?: return empty(drawing, WidgetFaces.noTrip, null, width, height)
        return drawing.next(WidgetFaces.next(flight, now, canLookUp = false), width, height).apply { setOnClickPendingIntent(android.R.id.background, opening(context, Screen.FlightDetail(flight.id))) }
    }

    private fun print(drawing: WidgetDrawing, print: WidgetDrawing.PrintPicture?, width: Float, height: Float): RemoteViews = if (print == null) empty(
        drawing, EmptyFace(tr("No prints yet"), tr("Each flight you finish becomes a print."), EmptyFace.Opens.AddFlight), null, width, height,
    ) else drawing.print(print).apply { setOnClickPendingIntent(android.R.id.background, opening(context, Screen.PrintOf(print.flightId))) }

    private fun next(drawing: WidgetDrawing, id: Int, state: FlightsState, now: Instant, width: Float, height: Float): RemoteViews {
        val pick = pick(id)
        val flight = WidgetFaces.flight(state, pick, now) ?: return empty(drawing, WidgetFaces.empty(pick), id, width, height)
        return drawing.next(WidgetFaces.next(flight, now, canLookUp = state.source.canLookUp), width, height).apply {
            setOnClickPendingIntent(android.R.id.background, opening(context, Screen.FlightDetail(flight.id)))
            if (width >= WidgetDrawing.WIDE_FROM) setOnClickPendingIntent(R.id.check, GlanceReceiver.check(context, flight.id))
        }
    }

    private fun trip(drawing: WidgetDrawing, state: FlightsState, now: Instant, width: Float, height: Float): RemoteViews {
        val face = WidgetFaces.trip(state.flights, now, state.settings.citizenship) ?: return empty(drawing, WidgetFaces.noTrip, null, width, height)
        return drawing.trip(face, width, height) { row, view, flight -> row.setOnClickPendingIntent(view, opening(context, Screen.FlightDetail(flight))) }
            .apply { setOnClickPendingIntent(android.R.id.background, opening(context, Screen.FlightDetail(face.legs[face.current].flightId))) }
    }

    private fun empty(drawing: WidgetDrawing, face: EmptyFace, id: Int?, width: Float, height: Float): RemoteViews = drawing.empty(face, width, height).apply {
        val tap = if (face.opens == EmptyFace.Opens.Picker && id != null) picking(id) else opening(context, Screen.AddFlight)
        setOnClickPendingIntent(android.R.id.background, tap)
    }

    private fun picking(id: Int): PendingIntent = PendingIntent.getActivity(
        context, id, Intent(context, WidgetPickActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** One drawing for each size the launcher may show this widget at, such as upright and on its side. */
    private fun update(id: Int, draw: (width: Float, height: Float) -> RemoteViews) {
        val options = manager.getAppWidgetOptions(id) ?: Bundle.EMPTY
        fun dp(key: String) = options.getInt(key).toFloat().takeIf { it > 0 } ?: UNKNOWN
        val sizes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BundleCompat.getParcelableArrayList(options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java).orEmpty().filter { it.width > 0 && it.height > 0 } else emptyList()
        val views = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && sizes.isNotEmpty()) RemoteViews(sizes.distinct().take(MOST_SIZES).associateWith { draw(it.width, it.height) })
        else {
            val upright = draw(dp(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), dp(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
            RemoteViews(draw(dp(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH), dp(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)), upright)
        }
        manager.updateAppWidget(id, views)
    }

    private companion object {
        val NEXT: List<Class<out KeepskyWidget>> = listOf(NextFlightWidget::class.java, NextFlightSmallWidget::class.java)
        val KINDS: List<Class<out KeepskyWidget>> = listOf(NextFlightWidget::class.java, NextFlightSmallWidget::class.java, TripWidget::class.java, CountdownWidget::class.java, PrintWidget::class.java)
        /** For a launcher that doesn't say how large a widget is. */
        const val UNKNOWN = 160f
        /** Android takes no more than 16. */
        const val MOST_SIZES = 16
    }
}

/** Does [block] after a broadcast, for as long as Android lets a receiver live. */
internal fun BroadcastReceiver.work(context: Context, block: suspend (Graph) -> Unit) {
    val result = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            withTimeoutOrNull(9_000) { block(context.graph) }
        } finally {
            result.finish()
        }
    }
}

/** Added, resized, or due for its safety check: every change is answered by drawing all of them. */
abstract class KeepskyWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // Not from the callbacks: one broadcast can call two of them, and only the first could wait for the drawing.
        if (intent.action != AppWidgetManager.ACTION_APPWIDGET_DELETED) work(context) {
            it.glance()
            it.schedule()
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) = Widgets(context).forget(appWidgetIds)
}

// The phone knows each kind by its class name. Never rename one: the widgets people have would be gone.

class NextFlightWidget : KeepskyWidget()
/** The same widget, offered at two by two. */
class NextFlightSmallWidget : KeepskyWidget()
class TripWidget : KeepskyWidget()
class CountdownWidget : KeepskyWidget()
class PrintWidget : KeepskyWidget()
