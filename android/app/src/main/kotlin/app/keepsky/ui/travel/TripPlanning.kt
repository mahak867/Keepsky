package app.keepsky.ui.travel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Settings
import app.keepsky.core.i18n.tr
import app.keepsky.core.travel.AirportRoutine
import app.keepsky.ui.kit.Field
import app.keepsky.ui.kit.IconTap
import app.keepsky.ui.kit.SwitchRow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.settings.Group
import app.keepsky.ui.settings.SettingsPage
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

/** How long you like to be at the airport, and what a change of planes needs to know about you. None of it is shared with anyone. */
@Composable
fun TripPlanningScreen(flights: FlightsModel, nav: Navigator) {
    val state by flights.state.collectAsState()
    val s = state.settings
    fun change(how: (Settings) -> Settings) = flights.updateSettings(how)
    fun routine(how: AirportRoutine.(Int) -> AirportRoutine): (Int) -> Unit = { v -> change { it.copy(routine = it.routine.how(v)) } }

    SettingsPage(tr("Trip planning"), nav) {
        if (!s.useRoutine) Group(tr("At the airport"), tr("Buffers are the minutes you want at the airport before departure.")) {
            Stepper(tr("Domestic buffer"), s.bufferDomestic, 30..240, 15) { v -> change { it.copy(bufferDomestic = v) } }
            Stepper(tr("International buffer"), s.bufferInternational, 45..300, 15) { v -> change { it.copy(bufferInternational = v) } }
        }
        Group(tr("Airport routine"), tr("When on, the total below replaces the domestic and international buffers in When to Leave.")) {
            SwitchRow(tr("Use my airport routine"), s.useRoutine, { v -> change { it.copy(useRoutine = v) } })
            if (s.useRoutine) {
                val r = s.routine
                Stepper(tr("Parking or drop-off"), r.parking, 0..120, 5, routine { copy(parking = it) })
                Stepper(tr("Bag drop"), r.bagDrop, 0..120, 5, routine { copy(bagDrop = it) })
                Stepper(tr("Security and passport control"), r.security, 0..120, 5, routine { copy(security = it) })
                Stepper(tr("Lounge or food"), r.lounge, 0..120, 5, routine { copy(lounge = it) })
                Stepper(tr("Walk to the gate"), r.walkToGate, 0..120, 5, routine { copy(walkToGate = it) })
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Space.l).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
                    Text(tr("Total at the airport"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Keepsky.colors.ink)
                    Text(tr("%@ min", r.total), style = Keepsky.type.figure, color = Keepsky.colors.ink)
                }
            }
        }
        if (s.travelMinutes.isNotEmpty()) Group(tr("Your way to the airport"), tr("The times you typed on a flight's page.")) {
            for ((code, minutes) in s.travelMinutes.toSortedMap()) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Space.l, end = Space.xs), Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
                Text(flights.airport(code)?.let { "$code · ${it.place}" } ?: code, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Keepsky.colors.ink)
                Text(tr("%@ min", minutes), style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.muted)
                IconTap(Icons.Rounded.Close, tr("Forget your time to %@", code), { change { it.copy(travelMinutes = it.travelMinutes - code) } }, tint = Keepsky.colors.muted)
            }
        }
        Group(tr("Connections"), tr("Citizenship helps estimate passport control on connections. It is never shared or posted.")) {
            // Kept here while typing, so the letters don't wait for the file.
            var typed by rememberSaveable(state.loaded) { mutableStateOf(s.citizenship) }
            Column(Modifier.padding(Space.l)) {
                Field(
                    tr("Citizenship (country), for connection timing"), typed, { v -> typed = v.take(60); change { it.copy(citizenship = v.take(60).trim()) } }, hint = tr("India"),
                    options = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                )
            }
        }
    }
}

/** A number of minutes with a step down and a step up. */
@Composable
private fun Stepper(title: String, value: Int, range: IntRange, step: Int, onChange: (Int) -> Unit) {
    val c = Keepsky.colors
    val name = @Composable { m: Modifier -> Text(title, m, style = MaterialTheme.typography.bodyLarge, color = c.ink) }
    val change = @Composable {
        IconTap(Icons.Rounded.Remove, tr("%@, %@ minutes less", title, step), { onChange((value - step).coerceIn(range)) }, tint = c.route, enabled = value > range.first)
        Text(
            tr("%@ min", value), Modifier.widthIn(min = 64.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = Keepsky.type.small, color = c.ink, textAlign = TextAlign.Center, maxLines = 1,
        )
        IconTap(Icons.Rounded.Add, tr("%@, %@ minutes more", title, step), { onChange((value + step).coerceIn(range)) }, tint = c.route, enabled = value < range.last)
    }
    if (LocalDensity.current.fontScale >= 1.4f) Column(Modifier.fillMaxWidth().padding(top = Space.m)) {
        name(Modifier.padding(horizontal = Space.l))
        Row(verticalAlignment = Alignment.CenterVertically) { change() }
    } else Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = Space.l, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        name(Modifier.weight(1f))
        change()
    }
}
