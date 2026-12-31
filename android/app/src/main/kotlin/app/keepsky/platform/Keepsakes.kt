package app.keepsky.platform

import android.content.Context
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import app.keepsky.R
import app.keepsky.ui.keepsake.HandTilt
import app.keepsky.ui.keepsake.WindowPicture
import app.keepsky.ui.keepsake.WindowPictures
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** The plane window's pictures, from the app itself. */
fun windowPictures(context: Context): WindowPictures {
    val resources = context.applicationContext.resources
    return WindowPictures { which ->
        val file = when (which) {
            WindowPicture.SkyNight -> R.drawable.window_sky_night
            WindowPicture.SkyDusk -> R.drawable.window_sky_dusk
            WindowPicture.SkySun -> R.drawable.window_sky_sun
            WindowPicture.SkyDay -> R.drawable.window_sky_day
            WindowPicture.RimDark -> R.drawable.window_rim_dark
            WindowPicture.RimLight -> R.drawable.window_rim_light
            WindowPicture.Sunlight -> R.drawable.window_sunlight
        }
        BitmapFactory.decodeResource(resources, file)?.asImageBitmap()
    }
}

/** How the phone is held, from its gravity sensor, which needs no permission. Off while the app isn't on screen. */
class PhoneTilt(private val activity: ComponentActivity) : HandTilt {
    override fun lean(): Flow<Offset> = callbackFlow {
        val sensors = activity.getSystemService(SensorManager::class.java)
        val gravity = sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val display = activity.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        var rest: Offset? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = -event.values[0] / SensorManager.GRAVITY_EARTH
                val y = -event.values[1] / SensorManager.GRAVITY_EARTH
                // The sensor's directions stay with the phone when the screen turns.
                val now = when (display?.rotation) {
                    Surface.ROTATION_90 -> Offset(-y, x)
                    Surface.ROTATION_180 -> Offset(-x, -y)
                    Surface.ROTATION_270 -> Offset(y, -x)
                    else -> Offset(x, y)
                }
                // However the phone is held when the pass opens is level; it eases back there when held still.
                val level = (rest ?: now).let { it + (now - it) * 0.01f }
                rest = level
                val lean = (now - level) * 2.6f
                trySend(Offset(lean.x.coerceIn(-1f, 1f), lean.y.coerceIn(-1f, 1f)))
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (gravity != null) sensors?.registerListener(listener, gravity, SensorManager.SENSOR_DELAY_UI)
        awaitClose { sensors?.unregisterListener(listener) }
    }.flowWithLifecycle(activity.lifecycle, Lifecycle.State.RESUMED)
}
