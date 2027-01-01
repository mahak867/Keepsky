package app.keepsky.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.keepsky.core.i18n.tr
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.Wordmark
import app.keepsky.ui.nav.Navigator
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
            for (line in listOf(
                tr("Your list of flights, your seats, booking codes and notes are kept on this phone, and on your other devices if you link them with a sync key. There are no ads and no analytics."),
                tr("A boarding pass you photograph, a file you open and your calendar are read on this phone, only when you tap for it. None of them is kept or sent."),
                tr("To look a flight up, Keepsky sends its number and date, an airport code or a plane's registration to its own server, with a random key made only for this. The server asks AeroDataBox, which doesn't learn who asked."),
                tr("For the weather, the phone asks the US weather service and Open-Meteo about the airports you fly from and to. They get the airport, never your flight or who you are."),
                tr("A live page and linked devices go through a Keepsky server, only once you switch them on. Both are encrypted on this phone first, and the server can't read them. Whoever has a live page's link sees the flight, never your seat, booking code or notes."),
                tr("The feed is separate, on a Keepsky server. It gets your profile, what you post and who you follow, never your seat, booking code or notes."),
                tr("\u201cYour routes\u201d and people to follow send the server up to 40 airport pairs you have flown, without dates or flight numbers. Linking a device sends your phone's model name."),
            )) Text(line, style = MaterialTheme.typography.bodyMedium, color = c.ink)
        }
        Group(tr("Where the data comes from"), tr("Keepsky isn't affiliated with any airline or data provider. For anything that matters, follow your airline.")) {
            LinkRow("AeroDataBox", { device.openUrl("https://aerodatabox.com") }, detail = tr("Schedules, gates and aircraft"))
            LinkRow("Aviation Weather Center", { device.openUrl("https://aviationweather.gov") }, detail = tr("Weather reports and forecasts for airports, public domain"))
            LinkRow("FAA", { device.openUrl("https://nasstatus.faa.gov") }, detail = tr("Holds on flights at airports in the United States"))
            LinkRow("Open-Meteo", { device.openUrl("https://open-meteo.com/") }, detail = tr("The weather where you land, CC BY 4.0"))
            LinkRow("Nager.Date", { device.openUrl("https://nagerholidays.com") }, detail = tr("Public holidays"))
            LinkRow("NASA", { device.openUrl("https://visibleearth.nasa.gov/collection/1484/blue-marble") }, detail = tr("Pictures of the Earth by day and its lights at night"))
            LinkRow("Natural Earth", { device.openUrl("https://www.naturalearthdata.com") }, detail = tr("Coastlines on the globe, public domain"))
            LinkRow("OurAirports", { device.openUrl("https://ourairports.com/data/") }, detail = tr("Airports, public domain"))
            LinkRow("OpenFlights", { device.openUrl("https://openflights.org/data") }, detail = tr("Airport cities and time zones, Open Database License"))
            LinkRow("Nunito", { device.openUrl("https://fonts.google.com/specimen/Nunito") }, detail = tr("The typeface for codes and times, SIL Open Font License"))
        }
    }
}
