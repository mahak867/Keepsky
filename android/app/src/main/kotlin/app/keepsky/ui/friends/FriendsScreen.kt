package app.keepsky.ui.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.keepsky.core.feed.FeedModel
import app.keepsky.core.friends.Comparing
import app.keepsky.core.friends.Friend
import app.keepsky.core.friends.FriendRequest
import app.keepsky.core.friends.FriendRules
import app.keepsky.core.i18n.tr
import app.keepsky.core.plan.PlanModel
import app.keepsky.ui.feed.FeedActions
import app.keepsky.ui.feed.largeText
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.Glyph
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

/** Who wants to connect, who is connected, and comparing with them. All of it is free but starting a comparison. */
@Composable
fun FriendsScreen(feed: FeedModel, plan: PlanModel, nav: Navigator) {
    val friends = LocalFriends.current
    val on by feed.state.collectAsState()
    val premium by plan.state.collectAsState()
    var asksPremium by rememberSaveable { mutableStateOf(false) }
    FriendsPage(tr("Friends"), feed, plan, nav) { list, state, actions ->
        val nobody = list.friends.isEmpty() && list.requests.isEmpty()
        LazyColumn(
            Modifier.widthIn(max = Space.reading).fillMaxSize(), contentPadding = PaddingValues(start = Space.edge, end = Space.edge, bottom = Space.xl),
        ) {
            item("behind") { Behind(state, on.online, friends::refresh, Modifier.padding(bottom = Space.m)) }
            if (nobody) item("empty") {
                Box(Modifier.fillParentMaxHeight(0.8f), contentAlignment = Alignment.Center) {
                    EmptyState(
                        Icons.Rounded.Group, tr("Connect with your friends"), tr("Send your link or show the code. Once you're connected, you can compare how far you've both flown."),
                        action = tr("Connect"), onAction = { nav.open(Screen.Connect) },
                    )
                }
            }
            if (list.requests.isNotEmpty()) item("requests") { Requests(list.requests, actions, Modifier.padding(bottom = Space.l)) }
            if (!nobody) item("title") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (list.friends.isEmpty()) tr("Connect with your friends") else tr("Your friends"), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = Keepsky.colors.ink)
                    PillButton(tr("Connect"), { nav.open(Screen.Connect) }, icon = Icons.Rounded.Add)
                }
            }
            items(list.friends, { it.id }, { "friend" }) { f ->
                FriendRow(f, nav) { if (f.comparing == Comparing.Asks || mayAsk(list, premium)) nav.open(Screen.Agree(f.id)) else if (premium.enabled) asksPremium = true else actions.say(tr("Starting a comparison is part of Keepsky Premium.")) }
                Box(Modifier.padding(start = 58.dp).fillMaxWidth().height(1.dp).background(Keepsky.colors.line.copy(alpha = 0.6f)))
            }
            item("room") { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
    if (asksPremium) PremiumQuestion(nav) { asksPremium = false }
}

@Composable
private fun FriendRow(f: Friend, nav: Navigator, onCompare: () -> Unit) {
    val totals = f.totals
    val line = when (f.comparing) {
        Comparing.On -> if (totals == null) tr("Comparing") else "${FriendRules.flights(totals.flights)}, ${FriendRules.countries(totals.countries)}"
        Comparing.Asked -> tr("Waiting for %@ to say yes", f.firstName)
        Comparing.Asks -> tr("Wants to compare with you")
        Comparing.Off -> tr("Not comparing yet")
    }
    val open = { nav.open(if (f.comparing == Comparing.On) Screen.Compare(f.id) else Screen.Friend(f.id)) }
    val button: (@Composable () -> Unit)? = when (f.comparing) {
        Comparing.Asks -> ({ PillButton(tr("Look##open"), onCompare, description = tr("Look at what %@ asks", f.firstName)) })
        Comparing.Off -> ({ PillButton(tr("Compare"), onCompare, tint = Keepsky.colors.ink, description = tr("Compare with %@", f.firstName)) })
        else -> null
    }
    val under = button != null && largeText
    Column(Modifier.fillMaxWidth().clip(Corner.tile).clickable(role = Role.Button, onClick = open)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            FriendLine(f.author, line, Modifier.weight(1f))
            if (button == null) Icon(Glyph.Forward, null, Modifier.padding(end = Space.m).size(20.dp), tint = Keepsky.colors.muted) else if (!under) button()
        }
        if (under) Box(Modifier.padding(start = 58.dp, bottom = Space.xs)) { button?.invoke() }
    }
}

/** People who used your link or code. Nobody is added before you say yes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Requests(requests: List<FriendRequest>, actions: FeedActions, modifier: Modifier = Modifier) {
    val friends = LocalFriends.current
    val device = LocalDevice.current
    val busy = remember { mutableStateOf(emptySet<String>()) }
    fun answer(r: FriendRequest, yes: Boolean) {
        if (r.id in busy.value) return
        busy.value += r.id
        actions.run(if (yes) tr("You and %@ are connected.", r.firstName) else null, then = { if (yes) device.tap(Device.Tap.Success) }) {
            friends.answer(r.id, yes).also { busy.value -= r.id }
        }
    }
    KeepskyCard(modifier) {
        SectionTitle(if (requests.size == 1) tr("Wants to connect") else tr("Want to connect"))
        requests.forEach { r ->
            val line = @Composable { m: Modifier -> FriendLine(r.author, if (r.via == "link") tr("Opened your link") else tr("Typed your code"), m) }
            val buttons = @Composable {
                PillButton(tr("Not now"), { answer(r, false) }, quiet = true, description = tr("Not now, %@", r.displayName))
                PillButton(tr("Accept"), { answer(r, true) }, description = tr("Accept %@", r.displayName))
            }
            BoxWithConstraints {
                if (maxWidth >= 320.dp && !largeText) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) { line(Modifier.weight(1f)); buttons() }
                else Column {
                    line(Modifier.fillMaxWidth())
                    FlowRow(Modifier.padding(start = if (largeText) 0.dp else 58.dp), horizontalArrangement = Arrangement.spacedBy(Space.xs)) { buttons() }
                }
            }
        }
        PrivacyLine(tr("They see your name and picture. Once you accept, you follow each other in the feed."))
    }
}
