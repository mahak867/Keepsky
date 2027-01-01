package app.keepsky.platform

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import app.keepsky.R
import app.keepsky.core.flight.DaysFace
import app.keepsky.core.flight.EmptyFace
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.flight.NextFace
import app.keepsky.core.flight.Tone
import app.keepsky.core.flight.TripFace
import app.keepsky.core.flight.WidgetFit
import app.keepsky.core.i18n.sentences
import app.keepsky.core.i18n.tr
import app.keepsky.core.keepsake.Print
import app.keepsky.ui.keepsake.Letters
import app.keepsky.ui.keepsake.PrintFormat
import app.keepsky.ui.keepsake.printPicture
import java.time.Duration
import java.time.Instant

/** The app's own choice of black, light or whatever the phone is set to. */
enum class WidgetLook {
    Black, Light, Auto;

    companion object {
        /** From the "appearance" setting. */
        fun of(appearance: String) = when (appearance) {
            "light" -> Light
            "system" -> Auto
            else -> Black
        }
    }
}

/** Starts the clock [id] counting down to [to]. It ticks by itself, without waking anything. */
internal fun RemoteViews.countDown(id: Int, to: Instant) {
    setChronometer(id, SystemClock.elapsedRealtime() + Duration.between(Instant.now(), to).toMillis(), null, true)
    setChronometerCountDown(id, true)
    setViewVisibility(id, View.VISIBLE)
}

internal fun RemoteViews.visible(id: Int, on: Boolean) = setViewVisibility(id, if (on) View.VISIBLE else View.GONE)

/** Text, or nothing at all where there is none. */
internal fun RemoteViews.words(id: Int, text: String?) {
    visible(id, !text.isNullOrEmpty())
    setTextViewText(id, text.orEmpty())
}

/** Puts the route line with the plane at [progress] into the box [id]. The drawable keeps room for the plane; at 0 it would draw nothing at all. */
internal fun RemoteViews.route(context: Context, id: Int, progress: Double, layout: Int) {
    val line = RemoteViews(context.packageName, layout)
    line.setProgressBar(R.id.line, 1000, (progress * 1000).toInt().coerceIn(1, 1000), false)
    removeAllViews(id)
    addView(id, line)
}

/** Draws the core's widget faces with the views a launcher can show. Sizes are in dp. */
class WidgetDrawing(private val context: Context, private val look: WidgetLook) {
    private val fontScale = context.resources.configuration.fontScale
    private val phoneIsDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    fun next(face: NextFace, width: Float, height: Float): RemoteViews = if (width >= WIDE_FROM) wide(face, width, height) else small(face, height)

    private fun small(face: NextFace, height: Float): RemoteViews = views(R.layout.widget_small, face.spoken).apply {
        val parts = WidgetFit.small(height, fontScale)
        visible(R.id.heading, WidgetFit.Part.Heading in parts)
        ink(R.id.number, listOfNotNull(face.friend, face.number, if (face.isSample) tr("Sample") else null).joinToString(" · "), Tone.Ink)
        tint(R.id.icon, "setColorFilter", Tone.Route)
        ink(R.id.route, face.route, Tone.Ink)
        ink(R.id.status, face.status.takeIf { WidgetFit.Part.Status in parts }, face.tone)
        ink(R.id.gate, face.gate.takeIf { WidgetFit.Part.Gate in parts }, Tone.Route)
        figure(face, WidgetFit.Part.Label in parts)
        line(face, WidgetFit.Part.Line in parts)
    }

    private fun wide(face: NextFace, width: Float, height: Float): RemoteViews = views(R.layout.widget_wide, face.spoken).apply {
        val parts = WidgetFit.wide(height, fontScale)
        visible(R.id.heading, WidgetFit.Part.Heading in parts)
        ink(R.id.number, listOf(face.friend.orEmpty(), face.number, if (face.isSample) tr("Sample") else face.airline).filter { it.isNotBlank() }.joinToString(" · "), Tone.Ink)
        ink(R.id.status, face.status.takeIf { it != face.value }, face.tone)
        for ((ids, stop) in listOf(Triple(R.id.from_code, R.id.from_time, R.id.from_note) to face.from, Triple(R.id.to_code, R.id.to_time, R.id.to_note) to face.to)) {
            ink(ids.first, stop.code, Tone.Ink)
            ink(ids.second, stop.time.takeIf { WidgetFit.Part.Times in parts }, if (stop.late) Tone.Warn else Tone.Ink)
            ink(ids.third, stop.note.takeIf { WidgetFit.Part.Notes in parts }, Tone.Route)
        }
        // The words beside the clock give way before the clock does.
        val room = width / fontScale
        figure(face, room >= 200)
        ink(R.id.duration, face.duration.takeIf { room >= 280 }, Tone.Muted)
        tint(R.id.check, "setColorFilter", Tone.Muted)
        visible(R.id.check, face.canCheck)
        setContentDescription(R.id.check, tr("Check for changes"))
        line(face, WidgetFit.Part.Line in parts)
    }

    private fun RemoteViews.figure(face: NextFace, labelled: Boolean) {
        ink(R.id.label, face.label.takeIf { labelled }, Tone.Muted)
        val to = face.ticksTo
        // Changed since it was worked out, on a slow phone.
        if (to != null && to > Instant.now()) {
            tint(R.id.tick, "setTextColor", Tone.Ink)
            countDown(R.id.tick, to)
            visible(R.id.value, false)
        } else {
            visible(R.id.tick, false)
            ink(R.id.value, face.value, if (face.tone == Tone.Bad) Tone.Bad else Tone.Ink)
        }
    }

    private fun RemoteViews.line(face: NextFace, on: Boolean) {
        // No way there for a flight that doesn't go.
        val goes = on && face.tone != Tone.Bad
        visible(R.id.line_box, goes)
        if (goes) route(context, R.id.line_box, face.progress, lineLayout)
    }

    fun trip(face: TripFace, width: Float, height: Float, onLeg: (RemoteViews, Int, String) -> Unit = { _, _, _ -> }): RemoteViews {
        val fit = WidgetFit.trip(height, fontScale, face.legs.size)
        val rows = face.rows(fit.legs)
        return views(R.layout.widget_trip, null).apply {
            ink(R.id.title, (if (face.isSample) "${face.title} · ${tr("Sample")}" else face.title).takeIf { fit.title }, Tone.Muted)
            ink(R.id.count, face.count.takeIf { fit.title }, Tone.Muted)
            ink(R.id.route, face.route.takeIf { fit.route }, Tone.Ink)
            ink(R.id.more, face.hidden(fit.legs).takeIf { fit.more }, Tone.Muted)
            removeAllViews(R.id.rows)
            rows.forEachIndexed { i, leg ->
                val current = leg === face.legs[face.current]
                val row = RemoteViews(context.packageName, R.layout.widget_leg)
                row.ink(R.id.leg_route, leg.route, Tone.Ink)
                if (width / fontScale < 200) row.setTextViewTextSize(R.id.leg_route, TypedValue.COMPLEX_UNIT_SP, 12f)
                row.ink(R.id.leg_number, leg.number, Tone.Muted)
                row.ink(R.id.leg_time, leg.time, if (leg.late) Tone.Warn else Tone.Ink)
                row.ink(R.id.leg_status, leg.status, leg.tone)
                row.tint(R.id.bar, "setColorFilter", if (current) Tone.Route else null)
                row.setContentDescription(R.id.leg, leg.spoken)
                onLeg(row, R.id.leg, leg.flightId)
                addView(R.id.rows, row)
                // The time to change belongs between two rows, not under the last one.
                if (i < rows.lastIndex) leg.connection?.let { c ->
                    val change = RemoteViews(context.packageName, R.layout.widget_change)
                    change.ink(R.id.change, c.text, if (c.tight) Tone.Warn else Tone.Muted)
                    addView(R.id.rows, change)
                }
            }
        }
    }

    fun days(face: DaysFace, height: Float): RemoteViews = views(R.layout.widget_days, face.spoken).apply {
        val room = height / fontScale
        tint(R.id.icon, "setColorFilter", Tone.Route)
        ink(R.id.number, (if (face.isSample) "${face.number} · ${tr("Sample")}" else face.number).takeIf { room >= 110 }, Tone.Muted)
        ink(R.id.value, face.days.toString(), Tone.Ink)
        ink(R.id.label, face.label, Tone.Muted)
        ink(R.id.route, face.route.takeIf { room >= 90 }, Tone.Ink)
        ink(R.id.status, face.date.takeIf { room >= 130 }, Tone.Route)
    }

    class PrintPicture(val flightId: String, val picture: Bitmap, val spoken: String)

    /** The print of the flight you finished last; a sample trip's only while there is none of your own. */
    fun newestPrint(state: FlightsState, now: Instant): PrintPicture? {
        fun newest(sample: Boolean) = Print.all(state.flights.filter { it.isSample == sample }, now).maxByOrNull { it.date }
        val own = newest(false)
        val print = own ?: newest(true) ?: return null
        val font = FontFamily(Font(R.font.nunito_bold, FontWeight.Bold), Font(R.font.nunito_extrabold, FontWeight.ExtraBold))
        val whole = printPicture(print, PrintFormat.Tile, Letters(createFontFamilyResolver(context), font), state.settings.useMiles).asAndroidBitmap()
        // All of a widget's pictures together may be no larger than one and a half screens.
        val small = Bitmap.createScaledBitmap(whole, 480, 600, true)
        return PrintPicture(print.flightId, small, listOfNotNull(if (own == null) tr("Sample data") else null, tr("%@ to %@", print.fromCity, print.toCity), tr("Latest print")).joinToString(". "))
    }

    fun print(print: PrintPicture): RemoteViews = views(R.layout.widget_print, print.spoken).apply { setImageViewBitmap(R.id.picture, print.picture) }

    fun empty(face: EmptyFace, width: Float, height: Float): RemoteViews = views(R.layout.widget_empty, sentences(listOf(face.title, face.hint))).apply {
        tint(R.id.icon, "setColorFilter", Tone.Route)
        ink(R.id.title, face.title, Tone.Ink)
        ink(R.id.hint, face.hint.takeIf { height / fontScale >= 105 || width >= WIDE_FROM }, Tone.Muted)
    }

    private fun views(layout: Int, spoken: String?) = RemoteViews(context.packageName, layout).apply {
        setInt(
            android.R.id.background, "setBackgroundResource",
            when (look) { WidgetLook.Black -> R.drawable.widget_card_black; WidgetLook.Light -> R.drawable.widget_card_light; WidgetLook.Auto -> R.drawable.widget_card_auto },
        )
        if (spoken != null) setContentDescription(android.R.id.background, spoken)
    }

    private val lineLayout: Int
        get() = when (look) { WidgetLook.Black -> R.layout.widget_line_black; WidgetLook.Light -> R.layout.widget_line_light; WidgetLook.Auto -> R.layout.widget_line_auto }

    private fun RemoteViews.ink(id: Int, text: String?, tone: Tone) {
        words(id, text)
        if (!text.isNullOrEmpty()) tint(id, "setTextColor", tone)
    }

    /** Null is the colour of a line that says nothing. From Android 12 on, a widget that follows the phone changes with it by itself. */
    private fun RemoteViews.tint(id: Int, how: String, tone: Tone?) {
        val (light, black) = when (tone) {
            Tone.Ink -> R.color.light_ink to R.color.black_ink
            Tone.Muted -> R.color.light_muted to R.color.black_muted
            Tone.Route -> R.color.light_route to R.color.black_route
            Tone.Ok -> R.color.light_ok to R.color.black_ok
            Tone.Warn -> R.color.light_warn to R.color.black_warn
            Tone.Bad -> R.color.light_bad to R.color.black_bad
            null -> R.color.light_line to R.color.black_line
        }
        when {
            look == WidgetLook.Auto && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> setColorInt(id, how, color(light), color(black))
            look == WidgetLook.Light || look == WidgetLook.Auto && !phoneIsDark -> setInt(id, how, color(light))
            else -> setInt(id, how, color(black))
        }
    }

    private fun color(@ColorRes id: Int) = context.getColor(id)

    companion object {
        /** From here on, in dp, there is room for both ends of the flight side by side. */
        const val WIDE_FROM = 220f
    }
}
