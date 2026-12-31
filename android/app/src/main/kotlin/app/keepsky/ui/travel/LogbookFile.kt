package app.keepsky.ui.travel

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.travel.CalendarEvent
import app.keepsky.core.travel.FlightCsv
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.shareText
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.settings.Group
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import java.time.Instant

/** Your flights as a file: out of the app, where the phone's own screen asks you to keep it. */
@Composable
fun LogbookFile(state: FlightsState, nav: Navigator, modifier: Modifier = Modifier) {
    val device = LocalDevice.current
    val mine = state.flights.any { !it.isSample }
    var said by remember { mutableStateOf<String?>(null) }
    if (mine) Group(tr("Your data"), modifier = modifier) {
        LinkRow(tr("Export all flights (CSV)"), {
            device.saveCsv(FlightCsv.FILE_NAME, FlightCsv.export(state.flights)) { saved ->
                said = if (saved) tr("Saved. It holds your seats and notes too, so keep it to yourself.") else tr("Couldn't save the file.")
                device.tap(if (saved) Device.Tap.Success else Device.Tap.Warning)
            }
        }, icon = Icons.Rounded.FileUpload, detail = tr("With your seats and notes"))
        said?.let { Text(it, Modifier.padding(start = Space.l, end = Space.l, bottom = Space.m).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.muted) }
    }
}

/** Opens the phone's calendar with the flight filled in. */
@Composable
fun CalendarButton(f: Flight, now: Instant, modifier: Modifier = Modifier) {
    val device = LocalDevice.current
    SoftButton(tr("Add to Calendar"), { device.addToCalendar(CalendarEvent.of(f, shareText(f, now))) }, modifier.fillMaxWidth(), Icons.Rounded.CalendarMonth)
}
