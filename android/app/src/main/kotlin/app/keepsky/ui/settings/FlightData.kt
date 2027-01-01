package app.keepsky.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightProblem
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

/** Whether Keepsky's server looks flights up, and what that means for your flights. There is nothing to set. */
@Composable
fun FlightDataScreen(flights: FlightsModel, nav: Navigator) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val state by flights.state.collectAsState()
    val now by rememberNow(15_000)
    val on = state.source.canLookUp
    val limit = state.problem?.takeIf { on && it.kind == FlightProblem.Kind.OverLimit }

    SettingsPage(tr("Flight data"), nav) {
        KeepskyCard {
            Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (on) Icons.Rounded.CheckCircle else Icons.Rounded.Schedule, null, Modifier.size(26.dp), tint = if (!on) c.muted else if (limit != null) c.warn else c.ok)
                Column {
                    Text(if (on) tr("Flight lookups are on") else tr("Flight lookups aren't on yet"), style = MaterialTheme.typography.titleMedium, color = c.ink)
                    val checked = state.lastRefresh
                    if (on && checked != null) Text(tr("%@ · Checked %@", state.source.name, Fmt.ago(checked, now)), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                }
            }
            if (limit != null) Notice(limit.message)
            Text(
                if (on) tr("Times, gates and delays come from AeroDataBox through Keepsky's server. Everyone who follows the same flight shares one answer, so it can be a little old. Each flight shows how old.")
                else tr("You can still add flights by hand. Keepsky counts down and reminds you by the times you type in."),
                style = MaterialTheme.typography.bodyMedium, color = c.muted,
            )
        }
        if (on) KeepskyCard {
            SectionTitle(tr("What the server learns"))
            Text(
                tr("To look a flight up, Keepsky sends its number and date, an airport code or a plane's registration to its own server, with a random key made only for this. The server asks AeroDataBox, which doesn't learn who asked."),
                style = MaterialTheme.typography.bodyMedium, color = c.muted,
            )
            SoftButton(tr("Open AeroDataBox"), { device.openUrl("https://aerodatabox.com") }, Modifier.fillMaxWidth())
        }
    }
}
