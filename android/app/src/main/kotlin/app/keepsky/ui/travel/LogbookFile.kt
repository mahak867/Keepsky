package app.keepsky.ui.travel

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FileDownload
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
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.shareText
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.settings.Group
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import java.time.Instant

/** Flights in from a file, and out to one that the phone's own screen asks you where to keep. */
@Composable
fun LogbookFile(state: FlightsState, nav: Navigator, modifier: Modifier = Modifier) {
    val device = LocalDevice.current
    val mine = state.flights.any { !it.isSample }
    var said by remember { mutableStateOf<String?>(null) }
    Group(tr("Your data"), modifier = modifier) {
        LinkRow(tr("Import past flights (CSV)"), { device.openText { ImportInbox.put(it); nav.open(Screen.ImportFlights) } }, icon = Icons.Rounded.FileDownload, detail = tr("From another app or a spreadsheet"))
        if (mine) LinkRow(tr("Export all flights (CSV)"), {
            device.saveCsv(FlightCsv.FILE_NAME, FlightCsv.export(state.flights)) { saved ->
                said = if (saved) tr("Saved. It holds your seats and notes too, so keep it to yourself.") else tr("Couldn't save the file.")
                device.tap(if (saved) Device.Tap.Success else Device.Tap.Warning)
            }
        }, icon = Icons.Rounded.FileUpload, detail = tr("With your seats and notes"))
        said?.let { Text(it, Modifier.padding(start = Space.l, end = Space.l, bottom = Space.m).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.muted) }
    }
}

/** The way from adding one flight to reading them out of a mail or a file. */
@Composable
fun ImportLink(nav: Navigator, modifier: Modifier = Modifier) = RowGroup(modifier) {
    LinkRow(tr("Paste confirmation email"), { ImportInbox.item = null; nav.open(Screen.ImportFlights) }, icon = Icons.Rounded.ContentPaste, detail = tr("Or a calendar invite, a boarding pass's text or a CSV file"))
}

/** Opens the phone's calendar with the flight filled in. */
@Composable
fun CalendarButton(f: Flight, now: Instant, modifier: Modifier = Modifier) {
    val device = LocalDevice.current
    SoftButton(tr("Add to Calendar"), { device.addToCalendar(CalendarEvent.of(f, shareText(f, now, lasting = true))) }, modifier.fillMaxWidth(), Icons.Rounded.CalendarMonth)
}
