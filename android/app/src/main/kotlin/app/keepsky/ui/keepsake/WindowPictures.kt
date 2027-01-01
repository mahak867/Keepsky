package app.keepsky.ui.keepsake

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import app.keepsky.core.keepsake.WindowLight
import app.keepsky.ui.theme.Keepsky
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The plane window's own pictures: four skies past a wing, its surround in both looks, and the sun on the surround. */
enum class WindowPicture { SkyNight, SkyDusk, SkySun, SkyDay, RimDark, RimLight, Sunlight }

/** Decodes each picture once, off the screen's thread. Until one is there, the window is drawn in plain colours. */
@Stable
class WindowPictures(private val decode: (WindowPicture) -> ImageBitmap?) {
    private val ready = mutableStateMapOf<WindowPicture, ImageBitmap>()

    operator fun get(which: WindowPicture): ImageBitmap? = ready[which]
    operator fun get(sky: WindowLight.Sky): ImageBitmap? = ready[of(sky)]

    suspend fun load(vararg which: WindowPicture) {
        for (p in which) if (p !in ready) withContext(Dispatchers.Default) { runCatching { decode(p) }.getOrNull() }?.let { ready[p] = it }
    }

    suspend fun load(light: WindowLight, dark: Boolean) =
        load(*setOfNotNull(of(light.under), of(light.over), if (dark) WindowPicture.RimDark else WindowPicture.RimLight, WindowPicture.Sunlight.takeIf { light.glow > 0 }).toTypedArray())

    companion object {
        fun of(sky: WindowLight.Sky): WindowPicture = when (sky) {
            WindowLight.Sky.Night -> WindowPicture.SkyNight
            WindowLight.Sky.Dusk -> WindowPicture.SkyDusk
            WindowLight.Sky.Sun -> WindowPicture.SkySun
            WindowLight.Sky.Day -> WindowPicture.SkyDay
        }
    }
}

val LocalWindowPictures = staticCompositionLocalOf<WindowPictures?> { null }

/** The pictures, with the ones for [light] on their way. */
@Composable
fun windowPictures(light: WindowLight): WindowPictures {
    val pictures = LocalWindowPictures.current ?: remember { WindowPictures { null } }
    val dark = Keepsky.colors.isDark
    LaunchedEffect(pictures, light.under, light.over, light.glow > 0, dark) { pictures.load(light, dark) }
    return pictures
}
