package app.keepsky.platform

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import app.keepsky.R
import app.keepsky.ui.globe.EarthPictures
import app.keepsky.ui.globe.EarthSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The satellite pictures of the Earth, from the app itself. About 50 MB while they are in use, so not for every phone. */
class PhoneEarth(private val context: Context) : EarthSource {
    override var pictures by mutableStateOf<EarthPictures?>(null)
        private set
    private val loading = Mutex()

    override val supported: Boolean = context.getSystemService(ActivityManager::class.java).let {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && it != null && !it.isLowRamDevice && it.memoryClass >= 192
    }

    override suspend fun load() = loading.withLock {
        if (pictures != null) return@withLock
        pictures = withContext(Dispatchers.IO) {
            // Without them the globe stays as it is drawn from the coastlines.
            try {
                val near = read(R.drawable.earth_day)
                EarthPictures(near.asImageBitmap(), Bitmap.createScaledBitmap(near, near.width / 2, near.height / 2, true).asImageBitmap(), read(R.drawable.earth_lamps).asImageBitmap())
            } catch (_: OutOfMemoryError) {
                null
            } catch (_: IllegalStateException) {
                null
            }
        }
    }

    private fun read(id: Int): Bitmap = checkNotNull(BitmapFactory.decodeResource(context.resources, id, BitmapFactory.Options().apply { inScaled = false }))
}
