package app.keepsky.ui.travel

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.sentences
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.AlertLevel
import app.keepsky.core.model.Flight
import app.keepsky.core.travel.AirportRoutine
import app.keepsky.core.travel.Places
import app.keepsky.core.travel.WhenToLeave
import app.keepsky.ui.kit.Field
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Motion
import app.keepsky.ui.theme.Space
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** The steps between the kerb and the gate, without the ones you skip. */
@Suppress("DEPRECATION")
internal fun AirportRoutine.steps(): List<Triple<ImageVector, String, Int>> = listOf(
    Triple(Icons.Rounded.LocalParking, tr("Parking"), parking), Triple(Icons.Rounded.Luggage, tr("Bag drop"), bagDrop),
    Triple(Icons.Rounded.Badge, tr("Security"), security), Triple(Icons.Rounded.LocalCafe, tr("Lounge"), lounge),
    Triple(Icons.Rounded.DirectionsWalk, tr("Walk to gate"), walkToGate),
).filter { it.third > 0 }

/** When to set off, from the time you say you need. Nothing here asks where you are. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LeaveCard(f: Flight, now: Instant, state: FlightsState, flights: FlightsModel, nav: Navigator, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val s = state.settings
    val airport = f.departure.airport
    val plan = WhenToLeave.plan(f, s)
    var editing by rememberSaveable(airport.code) { mutableStateOf(false) }
    KeepskyCard(modifier.animateContentSize(Motion.smooth(LocalReduceMotion.current))) {
        SectionTitle(tr("When to leave")) {
            if (plan != null && !editing) PillButton(tr("Edit"), { editing = true }, icon = Icons.Rounded.Edit, quiet = true, description = tr("Edit how long you need to %@", airport.code))
        }
        if (plan != null && !editing) {
            val passed = plan.leaveAt <= now
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(tr("Leave at %@", WhenToLeave.leaveTime(plan.leaveAt, f)), style = Keepsky.type.time, color = if (passed) c.warn else c.route)
                Text(Fmt.relative(plan.leaveAt, now), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = if (passed) c.warn else c.ink)
            }
            val reminds = !f.isSample && s.alertsOn && s.leaveReminder && f.alerts == AlertLevel.All && device.alertsAllowed.value && !passed
            Text(sentences(listOfNotNull(WhenToLeave.sentence(plan), if (reminds) tr("You'll get a reminder.") else null)), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            val skies = LocalSkies.current
            val holiday by produceState<String?>(null, airport.code, f.departure.best) { value = if (f.isSample) null else skies?.holiday(airport, f.departure.best) }
            holiday?.let { Text(tr("%@ can mean busy roads and queues.", it), style = MaterialTheme.typography.bodyMedium, color = c.warn) }
            if (WhenToLeave.isRushHour(plan.leaveAt, airport.zone)) Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Icon(Icons.Rounded.Warning, null, Modifier.padding(top = 1.dp).size(18.dp), tint = c.warn)
                Text(tr("Rush hour. The way there can take longer; check a map before you go."), style = MaterialTheme.typography.bodyMedium, color = c.warn)
            }
        } else TravelTime(f, s.travelMinutes[airport.code], WhenToLeave.bufferMinutes(f, s), canCancel = plan != null, onCancel = { editing = false }) { minutes ->
            flights.updateSettings { it.copy(travelMinutes = it.travelMinutes + (airport.code to minutes)) }
            editing = false
        }
        if (s.useRoutine) Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            for ((icon, title, minutes) in s.routine.steps()) StepRow(icon, title, minutes)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            PillButton(tr("Directions to %@", Places.shortTarget(airport, f.departure.terminal)), { device.openMap(airport.coord, Places.destinationName(airport, f.departure.terminal)) }, icon = Icons.Rounded.Map)
            // An alarm knows no date, so only when its time is still to come today or tonight.
            if (plan != null && !editing && plan.leaveAt > now + Duration.ofMinutes(2) && plan.leaveAt < now + Duration.ofHours(23)) PillButton(
                tr("Set an alarm"), { device.setAlarm(plan.leaveAt.atZone(ZoneId.systemDefault()).toLocalTime(), tr("Leave for %@", airport.code)) }, icon = Icons.Rounded.Alarm,
            )
            PillButton(tr("Trip planning"), { nav.open(Screen.TripPlanning) }, quiet = true)
        }
    }
}

@Composable
private fun TravelTime(f: Flight, before: Int?, buffer: Int, canCancel: Boolean, onCancel: () -> Unit, onSave: (Int) -> Unit) {
    val c = Keepsky.colors
    val code = f.departure.airport.code
    var typed by rememberSaveable(code) { mutableStateOf(before?.toString().orEmpty()) }
    var wrong by rememberSaveable(code) { mutableStateOf(false) }
    fun save() {
        val minutes = WhenToLeave.minutes(typed)
        wrong = minutes == null
        if (minutes != null) onSave(minutes)
    }
    Text(
        tr("Look up the way to %@ in your map app and type how long it takes. Keepsky works out when to set off, with %@ at the airport before departure.", code, Fmt.minutes(buffer)),
        style = MaterialTheme.typography.bodyMedium, color = c.muted,
    )
    Field(
        tr("Your time to %@, in minutes", code), typed, { typed = it.take(8); wrong = false }, hint = "45",
        problem = if (wrong) tr("Type a number of minutes, such as 45.") else null,
        options = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { save() }),
    )
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
        if (canCancel) SoftButton(tr("Cancel"), onCancel, Modifier.weight(1f))
        PrimaryButton(tr("Work out my leave time"), ::save, Modifier.weight(1.6f), enabled = typed.isNotBlank())
    }
}
