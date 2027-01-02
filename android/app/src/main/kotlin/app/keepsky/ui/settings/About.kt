package app.keepsky.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.keepsky.core.i18n.tr
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.Wordmark
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

@Composable
fun AboutScreen(version: String, nav: Navigator) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    SettingsPage(tr("About"), nav) {
        Column(Modifier.padding(horizontal = Space.xs)) {
            Wordmark(Modifier.padding(bottom = Space.s), 34.dp)
            Text(tr("Version %@", version), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        }
        KeepskyCard {
            SectionTitle(tr("Privacy"))
            Text(tr("Keepsky has no ads, no analytics, no tracking and no sign-in. Your flights stay on your device. The app talks to public weather services to show live data, and to a Keepsky server to look flights up and for sync, live pages and the flight feed."), style = MaterialTheme.typography.bodyMedium, color = c.ink)
            PillButton(tr("Read the privacy policy"), { nav.open(Screen.Privacy) }, icon = Icons.Rounded.Lock)
        }
        Group(tr("Where the data comes from"), tr("Keepsky isn't affiliated with any airline or data provider. For anything that matters, follow your airline.")) {
            LinkRow("AeroDataBox", { device.openUrl("https://aerodatabox.com") }, detail = tr("Schedules, gates and aircraft"))
            LinkRow("Aviation Weather Center", { device.openUrl("https://aviationweather.gov") }, detail = tr("Weather reports and forecasts for airports, public domain"))
            LinkRow("FAA", { device.openUrl("https://nasstatus.faa.gov") }, detail = tr("Holds on flights at airports in the United States"))
            LinkRow("Open-Meteo", { device.openUrl("https://open-meteo.com/") }, detail = tr("The weather where you land, CC BY 4.0"))
            LinkRow("Nager.Date", { device.openUrl("https://nagerholidays.com") }, detail = tr("Public holidays"))
            LinkRow("OpenStreetMap", { device.openUrl("https://www.openstreetmap.org/copyright") }, detail = tr("Gates and places inside airports, Open Database License"))
            LinkRow("NASA", { device.openUrl("https://visibleearth.nasa.gov/collection/1484/blue-marble") }, detail = tr("Pictures of the Earth by day and its lights at night"))
            LinkRow("Natural Earth", { device.openUrl("https://www.naturalearthdata.com") }, detail = tr("Coastlines on the globe, public domain"))
            LinkRow("OurAirports", { device.openUrl("https://ourairports.com/data/") }, detail = tr("Airports, public domain"))
            LinkRow("OpenFlights", { device.openUrl("https://openflights.org/data") }, detail = tr("Airport cities and time zones, Open Database License"))
            LinkRow("Nunito", { device.openUrl("https://fonts.google.com/specimen/Nunito") }, detail = tr("The typeface for codes and times, SIL Open Font License"))
        }
    }
}
