package app.keepsky.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightPick
import app.keepsky.core.flight.WidgetPick
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.ui.kit.AirlineTile
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.SampleBadge
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import java.time.Instant

/** What a "Next flight" widget follows. The phone opens this when the widget is changed, outside the app. */
@Composable
fun WidgetPickScreen(flights: List<Flight>, friends: List<Flight>, picked: WidgetPick, now: Instant, onPick: (WidgetPick) -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Keepsky.colors.sheet).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(tr("Flight to show"), onClose, Modifier.widthIn(max = Space.reading), backIcon = Icons.Rounded.Close, backLabel = tr("Close"))
        Column(
            Modifier.widthIn(max = Space.reading).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = Space.edge, end = Space.edge, top = Space.s, bottom = Space.xl).navigationBarsPadding().selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(Space.l),
        ) {
            RowGroup {
                Choice(tr("My next flight"), tr("Moves on to the one after it by itself"), picked == WidgetPick.Next, { onPick(WidgetPick.Next) }) {
                    Icon(Icons.Rounded.FlightTakeoff, null, Modifier.padding(horizontal = Space.s).size(24.dp), tint = Keepsky.colors.route)
                }
            }
            val shown = FlightPick.pickable(flights, now)
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                SectionTitle(tr("A flight I pick"), Modifier.padding(start = Space.xs))
                if (shown.isEmpty()) Text(tr("Add a flight in Keepsky first, then you can pick it here."), Modifier.padding(horizontal = Space.xs), style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.muted)
                else RowGroup {
                    for (f in shown) Choice(f.number, FlightPick.subtitle(f), picked == WidgetPick.One(f.id), { onPick(WidgetPick.One(f.id)) }, f.isSample) { AirlineTile(f.airlineIata) }
                }
            }
            val theirs = FlightPick.pickable(friends, now)
            if (theirs.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                SectionTitle(tr("Friends' flights"), Modifier.padding(start = Space.xs))
                RowGroup {
                    for (f in theirs) Choice(listOfNotNull(f.friendName, f.number).joinToString(" · "), FlightPick.subtitle(f), picked == WidgetPick.One(f.id), { onPick(WidgetPick.One(f.id)) }, f.isSample) { AirlineTile(f.airlineIata) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choice(title: String, detail: String, chosen: Boolean, onPick: () -> Unit, sample: Boolean = false, lead: @Composable () -> Unit) {
    val c = Keepsky.colors
    Row(
        Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton, onClick = onPick).heightIn(min = 64.dp).padding(start = Space.l, end = Space.m, top = Space.s, bottom = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically,
    ) {
        lead()
        Column(Modifier.weight(1f)) {
            // Side by side, or one under the other in large letters.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = c.ink)
                if (sample) SampleBadge()
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        RadioButton(chosen, null, colors = RadioButtonDefaults.colors(selectedColor = c.route, unselectedColor = c.muted))
    }
}
