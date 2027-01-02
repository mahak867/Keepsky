package app.keepsky

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import app.keepsky.core.friends.FollowLink
import app.keepsky.platform.Alerts
import app.keepsky.platform.AndroidDevice
import app.keepsky.platform.FeedPhotos
import app.keepsky.platform.PhoneTilt
import app.keepsky.platform.SharedTextReader
import app.keepsky.platform.SkyWeb
import app.keepsky.platform.windowPictures
import app.keepsky.ui.AppShell
import app.keepsky.ui.friends.LocalFriends
import app.keepsky.ui.globe.LocalEarthSource
import app.keepsky.ui.keepsake.LocalHandTilt
import app.keepsky.ui.keepsake.LocalWindowPictures
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.LocalPhotos
import app.keepsky.ui.kit.LocalPickedPhotos
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.pick
import app.keepsky.ui.share.LocalSharing
import app.keepsky.ui.sky.LocalSkySource
import app.keepsky.ui.theme.KeepskyColors
import app.keepsky.ui.theme.KeepskyTheme
import app.keepsky.ui.travel.ImportInbox
import app.keepsky.ui.travel.LocalAirportMap
import app.keepsky.ui.travel.LocalSkies
import app.keepsky.ui.update.LocalUpdates
import kotlinx.coroutines.launch

private val Nunito = FontFamily(Font(R.font.nunito_bold, FontWeight.Bold), Font(R.font.nunito_extrabold, FontWeight.ExtraBold))

/** The app's one activity. The screens are plain Compose and hold nothing from Android; what they need comes from here. */
class MainActivity : ComponentActivity() {
    private lateinit var device: AndroidDevice
    private var reduceMotion by mutableStateOf(false)
    /** What a tapped notification, widget or icon shortcut asks for, until the app has shown it. */
    private var asked by mutableStateOf<Screen?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val flights = graph.flights
        val giveUp = SystemClock.uptimeMillis() + LONGEST_SPLASH_MILLIS
        splash.setKeepOnScreenCondition { !flights.state.value.loaded && SystemClock.uptimeMillis() < giveUp }

        enableEdgeToEdge()
        // The app draws its own ground under the buttons, so the system needn't add a veil.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false

        device = AndroidDevice(this, graph.alerts)
        // Made again after the system closed it, the activity still has the old intent.
        if (savedInstanceState == null) take(intent)
        setContent { Content() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
    }

    /** Text or a file from another app's share sheet waits on the import screen, where the person picks what to add. */
    private fun take(intent: Intent?) {
        val reader = SharedTextReader(applicationContext)
        if (intent == null || !reader.isShare(intent)) { wanted(intent)?.let { asked = it }; return }
        lifecycleScope.launch {
            ImportInbox.put(reader.read(intent))
            asked = Screen.ImportFlights
        }
    }

    override fun onStart() {
        super.onStart()
        graph.visible = true
    }

    override fun onResume() {
        super.onResume()
        reduceMotion = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        device.returned()
        graph.billing.onScreen(this)
        graph.resumed()
        graph.updates?.returned()
    }

    override fun onStop() {
        super.onStop()
        graph.visible = false
    }

    /** Any app can start this activity with anything in it, so only the screens that notifications, widgets and icon shortcuts open are taken. */
    private fun wanted(intent: Intent?): Screen? {
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        // A friend's flight, tapped as a link. It is only shown: following it takes another tap.
        if (intent.action == Intent.ACTION_VIEW) return runCatching { intent.dataString }.getOrNull()?.takeIf { it.length <= 1_000 }?.let { FollowLink.find(it) }?.let { Screen.Follow(it) }
        val key = runCatching { intent.getStringExtra(Alerts.EXTRA_OPEN) }.getOrNull()?.takeIf { it.length <= 200 } ?: return null
        return Screen.parse(key)?.takeIf { it is Screen.FlightDetail || it == Screen.Activity || it == Screen.AddFlight }
    }

    @Composable
    private fun Content() {
        val graph = this@MainActivity.graph
        val appearance by graph.flights.state.pick { it.settings.appearance }
        val dark = when (appearance) {
            "light" -> false
            "dark" -> true
            else -> isSystemInDarkTheme()
        }
        var overGlobe by remember { mutableStateOf(false) }
        SideEffect {
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            // The globe is a night sky in both appearances.
            bars.isAppearanceLightStatusBars = !dark && !overGlobe
            bars.isAppearanceLightNavigationBars = !dark
            window.setBackgroundDrawable(ColorDrawable((if (dark) KeepskyColors.Dark else KeepskyColors.Light).ground.toArgb()))
        }
        val photos = remember { FeedPhotos(graph.feed, graph.photoLoader) }
        val window = remember { windowPictures(this@MainActivity) }
        val tilt = remember { PhoneTilt(this@MainActivity) }
        val earth = remember { graph.earth }
        val sky = remember { SkyWeb(this@MainActivity, device) }
        KeepskyTheme(dark, Nunito, reduceMotion) {
            CompositionLocalProvider(
                LocalDevice provides device, LocalPhotos provides photos, LocalPickedPhotos provides photos,
                LocalWindowPictures provides window, LocalHandTilt provides tilt, LocalEarthSource provides earth, LocalFriends provides graph.friends,
                LocalSharing provides graph.sharing, LocalUpdates provides graph.updates, LocalSkies provides graph.skies, LocalAirportMap provides graph.airportMap,
                LocalSkySource provides sky,
            ) {
                AppShell(
                    flights = graph.flights, feed = graph.feed, plan = graph.plan, version = BuildConfig.VERSION_NAME,
                    asked = asked, onShown = { asked = null },
                    onTop = { screen, isGlobe ->
                        overGlobe = isGlobe
                        graph.alerts.seen(screen)
                    },
                    backHandler = { enabled, onBack -> BackHandler(enabled, onBack) },
                )
            }
        }
    }

    private companion object {
        const val LONGEST_SPLASH_MILLIS = 2_000L
    }
}
