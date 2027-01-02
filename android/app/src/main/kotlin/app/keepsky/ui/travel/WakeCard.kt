package app.keepsky.ui.travel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.sentences
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.travel.WakePlan
import app.keepsky.core.travel.WhenToLeave
import app.keepsky.ui.kit.AlertsAnswer
import app.keepsky.ui.kit.ChoiceChip
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Whether an early flight has an alarm to show or to offer. */
fun wakes(f: Flight, now: Instant, state: FlightsState): Boolean =
    !f.isSample && (state.settings.wakes[f.id]?.let { it > now.toEpochMilli() } ?: (WakePlan.offer(f, state.settings, now) != null))

/** An alarm that rings in time for an early flight, and moves when the flight does. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WakeCard(f: Flight, now: Instant, state: FlightsState, flights: FlightsModel, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val s = state.settings
    val set = s.wakes[f.id]?.let(Instant::ofEpochMilli)
    val at = set ?: WakePlan.offer(f, s, now) ?: return
    val allowed by device.ringingAllowed
    // An alarm rings where the phone is, so this is the phone's own clock.
    val time = Fmt.time(at, ZoneId.systemDefault())
    KeepskyCard(modifier) {
        SectionTitle(tr("Wake-up alarm"))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(time, style = Keepsky.type.time, color = if (set != null) c.route else c.ink)
            Text(Fmt.relative(at, now), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
        }
        Text(
            sentences(
                listOfNotNull(
                    tr("%@ to get ready, then you leave at %@.", Fmt.minutes(s.getReady), WhenToLeave.leaveTime(WakePlan.leaveAt(f, s), f)),
                    if (WhenToLeave.plan(f, s) == null) tr("The way to the airport is a guess of %@ until you type yours above.", Fmt.minutes(WakePlan.ASSUMED_TRAVEL)) else null,
                    if (set != null && allowed && state.source.canLookUp) tr("If the flight moves by 15 minutes or more, the alarm moves with it.") else null,
                ),
            ),
            style = MaterialTheme.typography.bodyMedium, color = c.muted,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            for (minutes in WakePlan.readyChoices) ChoiceChip(Fmt.minutes(minutes), s.getReady == minutes, {
                // An alarm that is set follows right away, however small the change.
                flights.updateSettings { s -> s.copy(getReady = minutes).let { next -> if (set == null) next else next.copy(wakes = next.wakes + (f.id to maxOf(WakePlan.wakeAt(f, next), now + Duration.ofMinutes(1)).toEpochMilli())) } }
                device.tap()
            })
        }
        when {
            set == null -> PrimaryButton(tr("Wake me at %@", time), {
                flights.updateSettings { it.copy(wakes = it.wakes + (f.id to at.toEpochMilli())) }
                device.tap(Device.Tap.Success)
                if (!device.alertsAllowed.value) device.requestAlerts { if (it == AlertsAnswer.NotAsked) device.openAlertSettings() }
                else if (!allowed) device.allowRinging()
            }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Alarm)
            else -> {
                if (!allowed) {
                    Text(tr("It can't ring yet: your phone has to allow alarms from Keepsky."), style = MaterialTheme.typography.bodyMedium, color = c.warn)
                    PrimaryButton(tr("Allow alarms"), device::allowRinging, Modifier.fillMaxWidth())
                }
                PillButton(tr("Turn the alarm off"), { flights.updateSettings { it.copy(wakes = it.wakes - f.id) }; device.tap() }, icon = Icons.Rounded.AlarmOff, quiet = true)
            }
        }
    }
}
