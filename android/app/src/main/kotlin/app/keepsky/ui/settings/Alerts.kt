package app.keepsky.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Settings
import app.keepsky.core.i18n.tr
import app.keepsky.core.plan.PlanModel
import app.keepsky.core.plan.PremiumFeature
import app.keepsky.ui.kit.AlertsAnswer
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.SwitchRow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.premium.PremiumLock
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

@Composable
fun AlertsScreen(flights: FlightsModel, plan: PlanModel, nav: Navigator, feedAvailable: Boolean = true) {
    val c = Keepsky.colors
    val state by flights.state.collectAsState()
    val premium by plan.state.collectAsState()
    val device = LocalDevice.current
    val allowed by device.alertsAllowed
    val counts by device.countdownAllowed
    val s = state.settings
    val on = s.alertsOn && allowed
    fun change(how: (Settings) -> Settings) = flights.updateSettings(how)

    SettingsPage(tr("Alerts"), nav) {
        if (!allowed) KeepskyCard {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                Icon(Icons.Rounded.NotificationsOff, null, Modifier.padding(top = 2.dp).size(22.dp), tint = c.warn)
                Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Text(tr("Your phone is blocking alerts"), style = MaterialTheme.typography.titleMedium, color = c.ink)
                    Text(tr("Keepsky can't warn you about delays, gate changes or boarding until you allow notifications."), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                }
            }
            // Android stops asking after two refusals, and then only its own settings help.
            PrimaryButton(tr("Allow alerts"), { device.requestAlerts { if (it == AlertsAnswer.NotAsked) device.openAlertSettings() } }, Modifier.fillMaxWidth())
        }
        Group(null, tr("Gate changes, delays, cancellations and landings, for every flight in your list. You can turn down a single flight on its own page.")) {
            SwitchRow(tr("Flight alerts"), on, { v -> change { it.copy(alertsOn = v) } }, enabled = allowed)
        }
        Group(tr("On your lock screen"), tr("Starts 4 hours before you leave and goes 15 minutes after you land. You can hide it for one flight on the countdown itself or on the flight's page.")) {
            SwitchRow(tr("Countdown"), s.countdown && counts, { v -> change { it.copy(countdown = v) } }, detail = tr("Gate, countdown and changes until you land."), enabled = counts)
            // Only this kind is off there. When all are, the card at the top says so.
            if (allowed && !counts) SoftButton(tr("Allow it in your phone's settings"), device::openAlertSettings, Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s))
        }
        if (s.friends.isNotEmpty()) Group(null) {
            SwitchRow(tr("Friends' flights"), s.alertFriends, { v -> change { it.copy(alertFriends = v) } }, detail = tr("How much you hear about each person is on their page"), enabled = on)
        }
        Group(tr("Reminders")) {
            SwitchRow(tr("Morning-of summary"), s.morningSummary, { v -> change { it.copy(morningSummary = v) } }, detail = tr("At 7 on the day: times, gate and when to leave"), enabled = on)
            SwitchRow(tr("Check-in opens"), s.checkInReminder, { v -> change { it.copy(checkInReminder = v) } }, detail = tr("A day before you leave"), enabled = on)
            SwitchRow(tr("Time to leave"), s.leaveReminder, { v -> change { it.copy(leaveReminder = v) } }, detail = tr("Once you've typed how long you need to the airport"), enabled = on)
            SwitchRow(tr("Boarding soon"), s.boardingReminder, { v -> change { it.copy(boardingReminder = v) } }, detail = tr("With the gate, when boarding usually starts"), enabled = on)
        }
        if (premium.unlocked(PremiumFeature.EarlyWarnings)) Group(tr("Before the airline says so")) {
            SwitchRow(
                tr("Early delay warnings"), s.earlyWarnings, { v -> change { it.copy(earlyWarnings = v) } },
                detail = tr("When the plane coming for you is running late. Keepsky's own estimate."), enabled = on,
            )
        } else PremiumLock(PremiumFeature.EarlyWarnings, premium, { nav.open(Screen.Premium) })
        if (allowed) Group(tr("How they sound"), tr("Gate changes, delays, status and reminders each have their own sound and volume in the phone's settings, and can be turned off there one by one.")) {
            LinkRow(tr("Choose by kind"), device::openAlertSettings, icon = Icons.Rounded.Tune)
            LinkRow(tr("Send a test alert"), device::testAlert, icon = Icons.Rounded.NotificationsActive, arrow = false)
        }
        if (feedAvailable) Group(tr("Feed")) {
            SwitchRow(tr("Likes, comments and followers"), s.feedAlerts, { v -> change { it.copy(feedAlerts = v) } }, enabled = allowed)
        }
    }
}
