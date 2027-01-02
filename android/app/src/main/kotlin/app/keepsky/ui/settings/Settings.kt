package app.keepsky.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.i18n.tr
import app.keepsky.core.plan.PlanModel
import app.keepsky.ui.globe.LocalEarthSource
import app.keepsky.ui.kit.ChoiceChip
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.SwitchRow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.share.LocalSharing
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import app.keepsky.ui.update.UpdateSettings

/** A pushed screen of settings: a bar, then groups that scroll, never wider than reads well. */
@Composable
internal fun SettingsPage(title: String, nav: Navigator, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Keepsky.colors.sheet).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(title, { nav.back() }, Modifier.widthIn(max = Space.reading))
        Column(
            Modifier.widthIn(max = Space.reading).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(start = Space.edge, end = Space.edge, top = Space.s, bottom = Space.xl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Space.l), content = content,
        )
    }
}

@Composable
internal fun Group(title: String?, note: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.s)) {
        if (title != null) SectionTitle(title, Modifier.padding(start = Space.xs))
        RowGroup(content = content)
        if (note != null) Text(note, Modifier.padding(horizontal = Space.xs), style = MaterialTheme.typography.bodySmall, color = Keepsky.colors.muted)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(flights: FlightsModel, plan: PlanModel, nav: Navigator, version: String, feedAvailable: Boolean = true) {
    val state by flights.state.collectAsState()
    val premium by plan.state.collectAsState()
    val sync by LocalSharing.current.sync.state.collectAsState()
    val device = LocalDevice.current
    val settings = state.settings
    SettingsPage(tr("Settings"), nav) {
        if (premium.enabled) Group(null) {
            LinkRow(
                tr("Keepsky Premium"), { nav.open(Screen.Premium) }, icon = Icons.Rounded.WorkspacePremium,
                detail = if (premium.premium) null else tr("Early delay warnings, full statistics and more"), value = if (premium.premium) tr("On") else null,
            )
        }
        Group(tr("Flights")) {
            LinkRow(tr("Flight data"), { nav.open(Screen.FlightData) }, icon = Icons.Rounded.CellTower, detail = tr("Live times and gates"), value = if (state.source.canLookUp) tr("On") else tr("Off"))
            LinkRow(tr("Alerts"), { nav.open(Screen.Alerts) }, icon = Icons.Rounded.Notifications, value = if (settings.alertsOn && device.alertsAllowed.value) tr("On") else tr("Off"))
            LinkRow(tr("Trip planning"), { nav.open(Screen.TripPlanning) }, icon = Icons.Rounded.Route, detail = tr("When to leave, and time to change planes"))
        }
        Group(null) {
            SwitchRow(tr("Sample trips"), settings.sampleTrips, { on -> flights.updateSettings { it.copy(sampleTrips = on) } }, detail = tr("Made-up flights to try things with. Always marked."))
        }
        Group(tr("Sharing")) {
            LinkRow(tr("Friends' flights"), { nav.open(Screen.FriendFlights) }, icon = Icons.Rounded.Groups, detail = tr("Flights people share with you by link"), value = settings.friends.size.takeIf { it > 0 }?.toString())
            if (sync.available || sync.key != null) LinkRow(tr("Your devices"), { nav.open(Screen.Sync) }, icon = Icons.Rounded.Devices, detail = tr("The same flights on your iPhone, tablet and this phone"), value = if (sync.key != null) tr("On") else tr("Off"))
        }
        if (feedAvailable) Group(tr("Feed")) { LinkRow(tr("Your feed account"), { nav.open(Screen.FeedAccount) }, icon = Icons.Rounded.Person) }
        Group(tr("Display")) {
            Column(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, top = Space.m)) {
                Text(tr("Appearance"), style = MaterialTheme.typography.bodyLarge, color = Keepsky.colors.ink)
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    for ((key, name) in listOf("dark" to tr("Black"), "light" to tr("Light"), "system" to tr("Automatic"))) {
                        ChoiceChip(name, settings.appearance == key, { flights.updateSettings { it.copy(appearance = key) } })
                    }
                }
            }
            // Only where the phone can show it; the rest have the one globe.
            if (LocalEarthSource.current?.supported == true) Column(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, top = Space.m)) {
                Text(tr("Map style"), style = MaterialTheme.typography.bodyLarge, color = Keepsky.colors.ink)
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    for ((key, name) in listOf("satellite" to tr("Satellite"), "standard" to tr("Standard"))) {
                        ChoiceChip(name, settings.mapStyle == key, { flights.updateSettings { it.copy(mapStyle = key) } })
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, top = Space.m)) {
                Text(tr("Clock"), style = MaterialTheme.typography.bodyLarge, color = Keepsky.colors.ink)
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    for ((choice, name) in listOf(null to tr("As on the phone"), false to tr("12-hour"), true to tr("24-hour"))) {
                        ChoiceChip(name, settings.clock24 == choice, { flights.updateSettings { it.copy(clock24 = choice) } })
                    }
                }
            }
            AppIconChoice(Modifier.padding(start = Space.l, end = Space.l, top = Space.m))
            SwitchRow(tr("Miles instead of kilometres"), settings.useMiles, { on -> flights.updateSettings { it.copy(useMiles = on) } })
        }
        UpdateSettings(version)
        Group(null) {
            LinkRow(tr("Server"), { nav.open(Screen.Server) }, icon = Icons.Rounded.Dns, detail = settings.serverUrl.substringAfter("://").ifEmpty { tr("Where the feed lives") })
            LinkRow(tr("About Keepsky"), { nav.open(Screen.About) }, icon = Icons.Rounded.Info, detail = tr("Privacy, data sources and version"))
        }
    }
}
