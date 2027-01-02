package app.keepsky.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import app.keepsky.ui.settings.AppIcon
import app.keepsky.core.feed.PreparedPhoto
import app.keepsky.core.model.Coord
import app.keepsky.core.plane.Paint
import app.keepsky.core.travel.CalendarEvent
import app.keepsky.core.travel.SharedText
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalTime

/** What a screen may ask of the phone. Screens hold no Android types, so they can also be drawn on a desktop. */
interface Device {
    fun shareText(text: String)
    /** Hands a picture made in the app to whatever the person picks: a message, a story, their photos. [name] is the file's, without an ending. Says false when that failed. */
    fun shareImage(image: ImageBitmap, name: String, text: String, onDone: (Boolean) -> Unit = {})
    /** Whether [saveImage] works here without asking for a permission. */
    val canSaveImages: Boolean get() = false
    /** Keeps a picture made in the app among the phone's photos. */
    fun saveImage(image: ImageBitmap, name: String, onDone: (Boolean) -> Unit) = onDone(false)
    /** A picture from the app's own files as plain pixels, or null when this phone can't read it. */
    fun paint(bytes: ByteArray): Paint? = null
    /** Opaque pixels as a picture to show. */
    fun picture(pixels: IntArray, width: Int, height: Int): ImageBitmap? = null
    /** True while a screen reader is on: then nothing moves on by itself. */
    val screenReaderOn: Boolean get() = false
    /** Opens a page in the browser. Only for addresses written in the app. */
    fun openUrl(url: String)
    /** Shows a place in whichever map app the person has, under this [name]. */
    fun openMap(at: Coord, name: String)
    fun copy(text: String)
    /** Asks where to keep a CSV file, on the phone's own screen for that. Says true once it is written and false when it couldn't be; nothing when the person goes back. */
    fun saveCsv(name: String, text: String, onResult: (Boolean) -> Unit)
    /** The phone's own file picker, for text, CSV, calendar files, PDFs and pictures. Null when the file can't be read; nothing when the person goes back. */
    fun openText(onResult: (SharedText?) -> Unit)
    /** Takes a photo of a boarding pass with the phone's own camera app, which needs no permission, and reads it. Null when it can't be read; nothing when the person goes back. */
    fun photographPass(onResult: (SharedText?) -> Unit)
    /** Opens the camera and gives what the square codes in the picture say: null without a camera or a picture, empty when none was found. Says nothing when the person goes back. */
    fun photographCode(onResult: (List<String>?) -> Unit) = onResult(null)
    /** Looks for flights in the phone's calendar. The phone asks first, the first time. */
    fun readCalendar(onResult: (CalendarAnswer) -> Unit)
    /** Opens the phone's clock with an alarm filled in, for the next time it is [at] there. Setting it is up to the person. */
    fun setAlarm(at: LocalTime, label: String) = Unit
    /** Opens the calendar with the event filled in. Saving it is up to the person, so this needs no permission. */
    fun addToCalendar(event: CalendarEvent)
    /** The phone's own photo picker, which needs no permission. */
    fun pickPhoto(square: Boolean, onResult: (PickedPhoto) -> Unit)
    fun requestAlerts(onResult: (AlertsAnswer) -> Unit)
    fun openAlertSettings()
    /** Shows an alert like the ones to come, that says it is a test. */
    fun testAlert()
    val alertsAllowed: State<Boolean>
    /** The countdown is a kind of its own in the phone's settings, and can be off there while alerts are on. */
    val countdownAllowed: State<Boolean> get() = alertsAllowed
    /** Keepsky may ring at an exact minute, which the phone has a switch of its own for. */
    val ringingAllowed: State<Boolean> get() = alertsAllowed
    /** Opens a new mail in the person's own mail app. */
    fun writeMail(to: String, subject: String) = Unit
    /** Opens the phone's own page with that switch, or the one for alerts when those are off. */
    fun allowRinging() = Unit
    /** Keepsky's picture on the home screen. Null where it can't be changed. */
    var appIcon: AppIcon?
        get() = null
        set(_) = Unit
    /** What this device calls itself, for the list of linked devices. */
    val deviceName: String
    fun tap(kind: Tap = Tap.Light)

    enum class Tap { Light, Success, Warning }
}

sealed interface CalendarAnswer {
    data class Read(val shared: SharedText) : CalendarAnswer
    data object Refused : CalendarAnswer
    data object Unreadable : CalendarAnswer
}

sealed interface PickedPhoto {
    data object Cancelled : PickedPhoto
    data object Unreadable : PickedPhoto
    data class Ready(val photo: PreparedPhoto) : PickedPhoto
}

/** [NotAsked]: notifications are off and the phone no longer shows its question, so only its settings can turn them on. */
enum class AlertsAnswer { Allowed, Refused, NotAsked }

val LocalDevice = staticCompositionLocalOf<Device> { error("No device") }

/**
 * Draws a photo by its address: a server photo, `pending:` or `local:` for one still on the phone, `sample:<n>` for
 * the photos of the sample feed. While it loads, or when it can't, whatever is behind it shows.
 */
fun interface Photos {
    @Composable
    fun Photo(url: String, description: String?, scale: ContentScale, modifier: Modifier)
}

val LocalPhotos = staticCompositionLocalOf<Photos> { error("No photos") }

/** The time screens count from. Screenshots stop it. */
val LocalClock = staticCompositionLocalOf<() -> Instant> { { Instant.now() } }
val LocalClockRuns = staticCompositionLocalOf { true }

/** Now, again every [everyMillis] while on screen. */
@Composable
fun rememberNow(everyMillis: Long = 1000): State<Instant> {
    val clock = LocalClock.current
    val runs = LocalClockRuns.current
    return produceState(clock(), everyMillis, runs) {
        while (runs) {
            value = clock()
            delay(everyMillis - System.currentTimeMillis() % everyMillis)
        }
    }
}
