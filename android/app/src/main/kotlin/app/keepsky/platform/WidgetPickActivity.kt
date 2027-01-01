package app.keepsky.platform

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import app.keepsky.R
import app.keepsky.core.flight.WidgetPick
import app.keepsky.graph
import app.keepsky.ui.settings.WidgetPickScreen
import app.keepsky.ui.theme.KeepskyTheme
import kotlinx.coroutines.launch
import java.time.Instant

/** Picks the flight a "Next flight" widget follows. The launcher opens it, and waits to hear that it went well. */
class WidgetPickActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val widgets = Widgets(this)
        // Leaving without a choice keeps the widget, following the next flight.
        val answer = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        // Any app can start this activity, so only a widget of ours is taken.
        if (!widgets.isNextFlight(id)) {
            setResult(RESULT_CANCELED, answer)
            return finish()
        }
        setResult(RESULT_OK, answer)
        enableEdgeToEdge()
        setContent {
            val state by graph.flights.state.collectAsState()
            val dark = when (state.settings.appearance) {
                "light" -> false
                "system" -> isSystemInDarkTheme()
                else -> true
            }
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }
            KeepskyTheme(dark, FontFamily(Font(R.font.nunito_bold, FontWeight.Bold), Font(R.font.nunito_extrabold, FontWeight.ExtraBold))) {
                if (state.loaded) WidgetPickScreen(state.flights, state.friendFlights, widgets.pick(id), Instant.now(), onPick = { choose(widgets, id, it) }, onClose = ::finish)
            }
        }
    }

    private fun choose(widgets: Widgets, id: Int, pick: WidgetPick) {
        widgets.setPick(id, pick)
        lifecycleScope.launch {
            graph.glance()
            graph.schedule()
            finish()
        }
    }
}
