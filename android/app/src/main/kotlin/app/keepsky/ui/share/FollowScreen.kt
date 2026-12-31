package app.keepsky.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Fmt
import app.keepsky.core.flight.isSameFlight
import app.keepsky.core.friends.FollowLink
import app.keepsky.core.i18n.tr
import app.keepsky.ui.feed.Avatar
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.routeName
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.settings.SettingsPage
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

/** A flight someone sent you as a link: who sent it, which one it is, and one tap to follow it. Nothing is added before that. */
@Composable
fun FollowScreen(link: String, flights: FlightsModel, nav: Navigator) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val state by flights.state.collectAsState()
    val f = remember(link) { FollowLink.read(link, flights::airport) }
    SettingsPage(tr("Follow this flight"), nav) {
        if (f == null) {
            EmptyState(Icons.Rounded.LinkOff, tr("This link doesn't hold a flight"), tr("It may have been cut short on the way. Ask for it again."), action = tr("My flights"), onAction = { nav.back() })
            return@SettingsPage
        }
        val name = f.friendName.orEmpty()
        val known = state.friendFlights.firstOrNull { isSameFlight(it, f) }
        Row(Modifier.padding(horizontal = Space.xs).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
            Avatar(name, name, null, 46.dp)
            Text(tr("Sent by %@", name), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = c.ink)
        }
        KeepskyCard {
            Text(if (f.airlineName.isEmpty()) f.number else "${f.number} · ${f.airlineName}", style = MaterialTheme.typography.bodyMedium, color = c.muted)
            Route(f, f.departure.scheduled.minusSeconds(1), Keepsky.type.code)
            Column {
                Text(routeName(f), style = MaterialTheme.typography.bodyLarge, color = c.ink)
                val zone = f.departure.airport.zone
                Text(tr("%@, departs %@", Fmt.day(f.departure.scheduled, zone), Fmt.timeNamingZone(f.departure.scheduled, zone, f.departure.airport.place)), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            }
        }
        Column(Modifier.padding(horizontal = Space.xs), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            Point(
                Icons.Rounded.Notifications, c.sky,
                if (state.source.canLookUp) tr("You'll hear when it's late, cancelled, off the ground or landed. You choose how much on %@'s page.", name)
                else tr("It goes in your list with its scheduled times. Live changes and alerts need a flight-data key in Settings."),
            )
            Point(Icons.Rounded.Lock, c.muted, tr("%@ isn't told. It stays apart from your own flights and never counts as one of them.", name))
        }
        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            if (known != null) {
                Text(tr("Already in your flights"), Modifier.padding(horizontal = Space.xs), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                PrimaryButton(tr("Show flight"), { nav.replace(Screen.FlightDetail(known.id)) }, Modifier.fillMaxWidth())
            } else {
                PrimaryButton(tr("Follow this flight"), { val id = flights.add(f); device.tap(Device.Tap.Success); nav.replace(Screen.FlightDetail(id)) }, Modifier.fillMaxWidth())
                SoftButton(tr("Not now"), { nav.back() }, Modifier.fillMaxWidth())
            }
        }
    }
}
