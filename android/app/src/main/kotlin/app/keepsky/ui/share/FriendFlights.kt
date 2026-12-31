package app.keepsky.ui.share

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.FlightsState
import app.keepsky.core.flight.Fmt
import app.keepsky.core.friends.FriendAlerts
import app.keepsky.core.friends.FriendInsights
import app.keepsky.core.friends.FriendProfile
import app.keepsky.core.friends.RunwayRegular
import app.keepsky.core.friends.friendAlerts
import app.keepsky.core.friends.knowing
import app.keepsky.core.friends.withFriendAlerts
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.model.Flight
import app.keepsky.ui.feed.Avatar
import app.keepsky.ui.feed.ConfirmDialog
import app.keepsky.ui.flights.FlightActions
import app.keepsky.ui.flights.FlightRow
import app.keepsky.ui.flights.clip20
import app.keepsky.ui.kit.Bar
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.Field
import app.keepsky.ui.kit.Glyph
import app.keepsky.ui.kit.JustRemoved
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.settings.SettingsPage
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import app.keepsky.ui.travel.ConnectionRow
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Still of interest: until six hours after it should be in. */
fun FlightsState.friendsAhead(now: Instant): List<Flight> = friendFlights.filter { it.arrival.best > now - Duration.ofHours(6) }.sortedBy { it.departure.best }

/** What can be done to a friend's flight in a list. It has no alerts of its own, and nobody posts someone else's. */
@Composable
private fun actions(flights: FlightsModel, state: FlightsState, now: Instant, nav: Navigator): FlightActions {
    val device = LocalDevice.current
    val pages by LocalSharing.current.pages.state.collectAsState()
    return FlightActions(
        open = { nav.open(Screen.FlightDetail(it.id)) }, share = { device.shareText(shareMessage(it, now, pages.page(it.id, now), state.settings.displayName)) }, post = null, setAlerts = { _, _ -> },
        delete = { flights.remove(it.id); JustRemoved.flight = it; device.tap(Device.Tap.Warning) },
    )
}

/** The flights others sent you by link, and the people they came from. Nothing here needs an account or a server. */
@Composable
fun FriendFlightsScreen(flights: FlightsModel, nav: Navigator) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val state by flights.state.collectAsState()
    val now by rememberNow(30_000)
    val people = state.friendFlights.fold(state.settings) { s, f -> s.knowing(f.friendName) }.friends
    SettingsPage(tr("Friends' flights"), nav) {
        if (!state.loaded) return@SettingsPage
        if (people.isEmpty()) EmptyState(
            Icons.Rounded.Groups, tr("No friends' flights yet"), tr("When someone shares a Keepsky flight link with you, open it and the flight lands here, with alerts and a pickup plan."),
            action = tr("Invite a friend"), onAction = { device.shareText(tr("I'm tracking my flights with Keepsky. Send me yours and I'll follow along.")) },
        )
        val ahead = state.friendsAhead(now)
        val act = actions(flights, state, now, nav)
        val zone = ZoneId.systemDefault()
        fun day(at: Instant) = at.atZone(zone).toLocalDate()
        val (today, later) = ahead.partition { f -> day(f.departure.best) == day(now) || day(f.arrival.best) == day(now) || FlightClock.phase(f, now).let { it.hasDeparted && !it.isFinished } }
        if (today.isNotEmpty()) Group(tr("Today")) { today.forEachIndexed { i, f -> FlightRow(f, now, act, Modifier.clip20(i, today.size), divided = i < today.lastIndex) } }
        for (p in people) {
            val theirs = later.filter { it.friendName == p.name }
            if (theirs.isNotEmpty()) Group(p.name) { theirs.forEachIndexed { i, f -> FlightRow(f, now, act, Modifier.clip20(i, theirs.size), divided = i < theirs.lastIndex, names = false) } }
        }
        if (people.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                SectionTitle(tr("People"), Modifier.padding(start = Space.xs))
                RowGroup { for (p in people) PersonRow(p, state.friendFlights.count { it.friendName == p.name }) { nav.open(Screen.Person(p.name)) } }
                Text(tr("Alert level sets how much you hear about each person's flights."), Modifier.padding(horizontal = Space.xs), style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            val regulars = remember(state.flights, state.friendFlights) { FriendInsights.regulars(state.flights.filter { !it.isSample }, state.friendFlights) }
            if (regulars.isNotEmpty()) Regulars(regulars)
        }
        YourName(state.settings.displayName) { name -> flights.updateSettings { it.copy(displayName = name) } }
    }
}

@Composable
private fun Group(title: String, rows: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
    SectionTitle(title, Modifier.padding(start = Space.xs))
    Column(content = rows)
}

@Composable
private fun PersonRow(p: FriendProfile, shared: Int, onOpen: () -> Unit) {
    val c = Keepsky.colors
    val detail = if (shared == 0) tr("No flights shared yet") else trCount(shared, "%@ flight shared", "%@ flights shared")
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).heightIn(min = 64.dp).padding(horizontal = Space.l, vertical = Space.s).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(p.name, p.name, null, 40.dp)
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("$detail · ${tr("Alerts: %@", p.alerts.label)}", style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        Icon(Glyph.Forward, null, Modifier.size(20.dp), tint = c.muted)
    }
}

/** The airports you and they pass through most, and who does it most. */
@Composable
private fun Regulars(regulars: List<RunwayRegular>) {
    val c = Keepsky.colors
    val most = regulars.first().visits
    val big = LocalDensity.current.fontScale >= 1.4f
    KeepskyCard {
        SectionTitle(tr("Runway regulars"))
        regulars.forEachIndexed { i, r ->
            val who = r.topVisitor ?: tr("You")
            val visits = trCount(r.visits, "%@ visit", "%@ visits")
            Column(
                Modifier.clearAndSetSemantics { contentDescription = tr("Number %@: %@, %@, %@ visits, most by %@, %@ times", i + 1, r.airport.code, r.airport.place, r.visits, who, r.topVisitorCount) },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                    Text(r.airport.code, style = Keepsky.type.figure, color = c.ink)
                    Column(Modifier.weight(1f)) {
                        Text(r.airport.place, style = MaterialTheme.typography.bodyMedium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!big) Text(tr("Most: %@ (%@)", who, r.topVisitorCount), style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                    if (!big) Text(visits, style = Keepsky.type.small, color = c.ink)
                }
                if (big) Text(visits + " · " + tr("Most: %@ (%@)", who, r.topVisitorCount), style = MaterialTheme.typography.bodySmall, color = c.muted)
                Bar(r.visits / most.toFloat())
            }
        }
        Text(tr("Airports you and the flights shared with you pass through most, and who went there most."), style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}

@Composable
private fun YourName(kept: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    var name by rememberSaveable { mutableStateOf(kept) }
    KeepskyCard {
        SectionTitle(tr("Share your flights"))
        Field(
            tr("Your name on shared flights"), name, { name = it.take(40); onChange(name.trim()) }, hint = tr("A friend"),
            options = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        Text(
            tr("Share a flight from its own page. Links include the flight and times only, never your seat or booking code. People without the app still get a readable status in the message."),
            style = MaterialTheme.typography.bodySmall, color = Keepsky.colors.muted,
        )
    }
}

// One person

@Composable
fun PersonScreen(name: String, flights: FlightsModel, nav: Navigator) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val state by flights.state.collectAsState()
    val now by rememberNow(30_000)
    var asks by rememberSaveable { mutableStateOf(false) }
    val theirs = state.friendFlights.filter { it.friendName == name }.sortedByDescending { it.departure.best }
    val act = actions(flights, state, now, nav)
    SettingsPage(name, nav) {
        if (!state.loaded) return@SettingsPage
        if (theirs.isEmpty()) Text(tr("Nothing shared yet."), Modifier.padding(horizontal = Space.xs), style = MaterialTheme.typography.bodyLarge, color = c.muted)
        else Group(tr("Flights shared with you")) { theirs.forEachIndexed { i, f -> FlightRow(f, now, act, Modifier.clip20(i, theirs.size), divided = i < theirs.lastIndex, names = false) } }

        KeepskyCard {
            SectionTitle(tr("Alerts for %@'s flights", name))
            if (!state.settings.alertsOn || !state.settings.alertFriends || !device.alertsAllowed.value) Notice(tr("Alerts are off on this phone."), action = tr("Turn on"), onAction = { nav.open(Screen.Alerts) })
            else if (!state.source.canLookUp) Text(tr("Live changes need a flight-data key in Settings."), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            Levels(state.settings.friendAlerts(name)) { level -> flights.updateSettings { it.withFriendAlerts(name, level) }; device.tap() }
        }
        AirTime(name, theirs, state.flights.filter { !it.isSample }, now, state.settings.useMiles)
        val changes = remember(theirs, state.settings) { FriendInsights.connections(theirs, state.settings.citizenship, state.settings.useMiles) }
        if (changes.isNotEmpty()) KeepskyCard {
            SectionTitle(tr("Connections"))
            for (plan in changes) Column {
                Text("${plan.first.arrival.airport.code}: ${plan.first.number} → ${plan.next.number}", style = MaterialTheme.typography.bodyLarge, color = c.ink)
                Text(Fmt.dayYear(plan.first.arrival.best, plan.first.arrival.airport.zone), style = MaterialTheme.typography.bodySmall, color = c.muted)
                ConnectionRow(plan)
            }
        }
        SoftButton(tr("Remove %@", name), { asks = true }, Modifier.fillMaxWidth(), Icons.Rounded.PersonRemove, tint = c.bad)
    }
    if (asks) ConfirmDialog(
        tr("Remove %@?", name), tr("Their shared flights are deleted from this device too. They come back if they share them again."),
        if (theirs.isEmpty()) tr("Remove") else tr("Remove and delete their flights"), { asks = false },
    ) {
        asks = false
        flights.removeFriend(name)
        nav.back()
    }
}

@Composable
private fun Levels(level: FriendAlerts, onChange: (FriendAlerts) -> Unit) {
    val c = Keepsky.colors
    Column(Modifier.selectableGroup()) {
        for (l in FriendAlerts.entries.reversed()) Row(
            Modifier.fillMaxWidth().clip(Corner.tile).selectable(l == level, role = Role.RadioButton) { onChange(l) }.heightIn(min = Space.touch),
            horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(l == level, null, colors = RadioButtonDefaults.colors(selectedColor = c.route, unselectedColor = c.muted))
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(l.label, style = MaterialTheme.typography.bodyLarge, color = c.ink)
                Text(l.detail, style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
    }
}

/** Their landed flights beside yours, and what that doesn't cover. */
@Composable
private fun AirTime(name: String, theirs: List<Flight>, mine: List<Flight>, now: Instant, miles: Boolean) {
    val c = Keepsky.colors
    val t = FriendInsights.totals(theirs, now)
    KeepskyCard {
        SectionTitle(tr("Shared air time"))
        if (t.flights == 0) {
            Text(tr("Once a flight %@ shared with you has landed, you can compare it with your own here.", name), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            return@KeepskyCard
        }
        val m = FriendInsights.totals(mine, now)
        val rows = listOf(
            Triple(tr("Flights"), "${t.flights}", "${m.flights}"), Triple(tr("Countries"), "${t.countries.size}", "${m.countries.size}"),
            Triple(tr("Distance"), Fmt.distance(t.km, miles), Fmt.distance(m.km, miles)), Triple(tr("Hours"), Fmt.number(t.hours, 1), Fmt.number(m.hours, 1)),
        )
        if (LocalDensity.current.fontScale >= 1.4f) for ((what, their, your) in rows) Column(Modifier.clearAndSetSemantics { contentDescription = tr("%@: %@ %@, you %@", what, name, their, your) }) {
            Text(what, style = MaterialTheme.typography.bodyMedium, color = c.muted)
            Text("$name: $their", style = Keepsky.type.small, color = c.ink)
            Text(tr("You: %@", your), style = Keepsky.type.small, color = c.ink)
        } else {
            Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                Text("", Modifier.weight(1f))
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = c.sky, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr("You"), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = c.ink, textAlign = TextAlign.End)
            }
            for ((what, their, your) in rows) Row(
                Modifier.clearAndSetSemantics { contentDescription = tr("%@: %@ %@, you %@", what, name, their, your) }, horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(what, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                Text(their, Modifier.weight(1f), style = Keepsky.type.small, color = c.ink, textAlign = TextAlign.End)
                Text(your, Modifier.weight(1f), style = Keepsky.type.small, color = c.ink, textAlign = TextAlign.End)
            }
        }
        val both = t.countries.intersect(m.countries).sorted()
        if (both.isNotEmpty()) Text(tr(if (both.size == 1) "You've both flown in %@ country: %@" else "You've both flown in %@ countries: %@", both.size, both.joinToString(", ")), style = MaterialTheme.typography.bodyMedium, color = c.ink)
        Text(tr("This only covers flights %@ shared with you, so their real totals are probably higher. Yours counts all of your completed flights.", name), style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}
