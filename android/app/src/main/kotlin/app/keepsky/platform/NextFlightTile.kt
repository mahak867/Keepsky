package app.keepsky.platform

import android.annotation.SuppressLint
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.keepsky.R
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.FlightPick
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.graph
import app.keepsky.ui.nav.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant

/** The next flight as a tile in the quick settings: where to, when, and from which gate. A tap opens it. */
class NextFlightTile : TileService() {
    private var work: Job? = null
    private var shown: String? = null

    override fun onStartListening() {
        work?.cancel()
        work = CoroutineScope(Dispatchers.Main).launch {
            val now = Instant.now()
            show(FlightPick.featured(graph.flights.state.first { it.loaded }.flights, now), now)
        }
    }

    override fun onStopListening() {
        work?.cancel()
        // So that the next look, perhaps at a locked phone, doesn't begin with the last trip.
        neutral()
    }

    private fun neutral() {
        val tile = qsTile ?: return
        tile.label = getString(R.string.widget_next)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = ""
        tile.contentDescription = tile.label
        tile.updateTile()
    }

    private fun show(f: Flight?, now: Instant) {
        shown = f?.id
        val tile = qsTile ?: return
        // The tile can be seen without unlocking the phone, so then it says nothing about the trip.
        val open = f != null && !isLocked
        tile.label = if (open) "${f!!.departure.airport.code} → ${f.arrival.airport.code}" else getString(R.string.widget_next)
        val words = if (open) about(f!!, now) else ""
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = words
        tile.contentDescription = listOf(tile.label, words).filter { it.isNotEmpty() }.joinToString(". ")
        tile.state = if (f == null) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.updateTile()
    }

    private fun about(f: Flight, now: Instant): String {
        val phase = FlightClock.phase(f, now)
        val gate = f.departure.gate?.takeIf { it.isNotBlank() && !phase.hasDeparted }?.let { tr("Gate %@", it) }
        val time = when {
            phase == FlightPhase.Cancelled || phase == FlightPhase.Diverted || phase == FlightPhase.Arrived -> phase.label
            phase.hasDeparted -> tr("Lands at %@", Fmt.time(FlightClock.landing(f), f.arrival.airport.zone))
            else -> tr("Departs %@", Fmt.time(f.departure.best, f.departure.airport.zone))
        }
        return listOfNotNull(if (f.isSample) tr("Sample") else null, time, gate).joinToString(" · ")
    }

    override fun onClick() {
        val screen = shown?.let(Screen::FlightDetail) ?: Screen.AddFlight
        if (isLocked) unlockAndRun { open(screen) } else open(screen)
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun open(screen: Screen) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) startActivityAndCollapse(opening(this, screen))
        else @Suppress("DEPRECATION") startActivityAndCollapse(openingIntent(this, screen))
    }
}
