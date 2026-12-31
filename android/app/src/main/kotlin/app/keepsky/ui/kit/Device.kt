package app.keepsky.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import app.keepsky.core.feed.PreparedPhoto
import kotlinx.coroutines.delay
import java.time.Instant

/** What a screen may ask of the phone. Screens hold no Android types, so they can also be drawn on a desktop. */
interface Device {
    fun shareText(text: String)
    /** Hands a picture made in the app to whatever the person picks: a message, a story, their photos. [name] is the file's, without an ending. */
    fun shareImage(image: ImageBitmap, name: String, text: String)
    /** Whether [saveImage] works here without asking for a permission. */
    val canSaveImages: Boolean get() = false
    /** Keeps a picture made in the app among the phone's photos. */
    fun saveImage(image: ImageBitmap, name: String, onDone: (Boolean) -> Unit) = onDone(false)
    /** True while a screen reader is on: then nothing moves on by itself. */
    val screenReaderOn: Boolean get() = false
    /** Opens a page in the browser. Only for addresses written in the app. */
    fun openUrl(url: String)
    fun copy(text: String)
    /** The phone's own photo picker, which needs no permission. */
    fun pickPhoto(square: Boolean, onResult: (PickedPhoto) -> Unit)
    fun requestAlerts(onResult: (AlertsAnswer) -> Unit)
    fun openAlertSettings()
    val alertsAllowed: State<Boolean>
    /** What this device calls itself, for the list of linked devices. */
    val deviceName: String
    fun tap(kind: Tap = Tap.Light)

    enum class Tap { Light, Success, Warning }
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
