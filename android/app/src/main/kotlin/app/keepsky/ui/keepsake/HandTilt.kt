package app.keepsky.ui.keepsake

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.flow.Flow

/** How the phone is held, as a lean from -1 to 1 each way. Listens only while someone collects it. */
fun interface HandTilt {
    fun lean(): Flow<Offset>
}

val LocalHandTilt = staticCompositionLocalOf<HandTilt?> { null }
