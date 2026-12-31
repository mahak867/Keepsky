package app.keepsky.ui.keepsake

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalFontFamilyResolver
import app.keepsky.core.i18n.tr
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.theme.LocalDisplayFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Makes a picture when someone wants to share or keep it, and says how that went. */
@Stable
class PictureMaker internal constructor(private val scope: CoroutineScope, private val device: Device, private val make: () -> ImageBitmap, private val name: () -> String) {
    var sharing by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set
    var note by mutableStateOf<String?>(null)
        private set

    fun share() {
        if (sharing || saving) return
        sharing = true
        draw({ sharing = false }) { device.shareImage(it, file(), "") { sent ->
            if (!sent) { note = tr("The picture couldn't be made. Try again."); device.tap(Device.Tap.Warning) }
        } }
    }

    fun save() {
        if (sharing || saving) return
        saving = true
        draw({ }) {
            device.saveImage(it, file()) { kept ->
                saving = false
                note = if (kept) tr("Saved to Photos.") else tr("The picture couldn't be saved. Try again, or share it.")
                device.tap(if (kept) Device.Tap.Success else Device.Tap.Warning)
            }
        }
    }

    /** An airport nobody knows has question marks for a code, which a file's name can't hold. */
    private fun file() = name().filter { it.isLetterOrDigit() || it == '-' }

    private fun draw(after: () -> Unit, then: (ImageBitmap) -> Unit) {
        note = null
        scope.launch {
            try {
                then(withContext(Dispatchers.Default) { make() })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // A phone that is out of memory can't make a picture this large.
                saving = false
                note = tr("The picture couldn't be made. Try again.")
            } finally {
                after()
            }
        }
    }
}

@Composable
fun rememberPictureMaker(name: String, draw: (Letters) -> ImageBitmap): PictureMaker {
    val scope = rememberCoroutineScope()
    val device = LocalDevice.current
    val resolver = LocalFontFamilyResolver.current
    val display = LocalDisplayFont.current
    val latest by rememberUpdatedState(draw)
    val title by rememberUpdatedState(name)
    // Letters of its own each time: the screen's are in use on the screen's thread.
    return remember(scope, device, resolver, display) { PictureMaker(scope, device, { latest(Letters(resolver, display)) }, { title }) }
}
