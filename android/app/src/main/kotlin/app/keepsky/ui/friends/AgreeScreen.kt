package app.keepsky.ui.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.keepsky.core.feed.FeedException
import app.keepsky.core.feed.FeedModel
import app.keepsky.core.friends.Comparing
import app.keepsky.core.friends.FriendRules
import app.keepsky.core.friends.needsPremium
import app.keepsky.core.i18n.tr
import app.keepsky.core.plan.PlanModel
import app.keepsky.ui.feed.largeText
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import kotlinx.coroutines.launch

/** What comparing shares, before either person says yes to it. Going back leaves the question open, unlike "No thanks". */
@Composable
fun AgreeScreen(id: String, feed: FeedModel, plan: PlanModel, nav: Navigator) = FriendsPage(tr("Compare"), feed, plan, nav) { _, state, _ ->
    val friends = LocalFriends.current
    val device = LocalDevice.current
    val premium by plan.state.collectAsState()
    val scope = rememberCoroutineScope()
    val c = Keepsky.colors
    val f = state.friend(id)
    var busy by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf<String?>(null) }
    var asksPremium by remember { mutableStateOf(false) }
    if (f == null) return@FriendsPage Gone(nav)
    LaunchedEffect(f.comparing) { if (f.comparing == Comparing.On) nav.replace(Screen.Compare(id)) }

    val asks = f.comparing == Comparing.Asks
    fun yes() {
        busy = true
        scope.launch {
            friends.agree(id).fold({
                device.tap(Device.Tap.Success)
                // Both said yes: the comparison takes this screen's place by itself.
                if (it != Comparing.On) nav.back()
            }) { e -> if (e.needsPremium && premium.enabled) asksPremium = true else refused = (e as FeedException).problem.message }
            busy = false
        }
    }
    fun no() {
        if (!asks) { nav.back(); return }
        busy = true
        scope.launch {
            val problem = friends.stop(id)
            busy = false
            if (problem == null) nav.back() else refused = problem.message
        }
    }
    val landed by produceState<Int?>(null, friends) { value = friends.myCard().all.flights }
    Column(Modifier.widthIn(max = Space.reading).fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Space.edge).padding(top = Space.xs, bottom = Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.xl),
        ) {
            FriendLine(f.author, if (asks) tr("Wants to compare with you") else tr("Not comparing yet"))
            Text(tr("Compare with %@?", f.firstName), style = Keepsky.type.title, color = c.ink)
            Shared(tr("You both see"), Icons.Rounded.Check, c.ok, sharedByComparing)
            Shared(tr("Never shared"), Icons.Rounded.Close, c.muted, neverShared)
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                landed?.let { n ->
                    Small(if (n == 0) tr("This phone has no landed flights of yours, so your side starts at zero.") else tr("Counted from %@ you've landed, as saved on this phone.", FriendRules.flights(n)))
                }
                if (!asks) Small(tr("%@ has to say yes too.", f.firstName))
                Small(tr("Either of you can stop at any time, and your totals are then deleted from the server."))
            }
            refused?.let { Notice(it) }
        }
        val buttons = @Composable { m: Modifier ->
            SoftButton(if (asks) tr("No thanks") else tr("Not now"), ::no, m, enabled = !busy)
            PrimaryButton(if (asks) tr("Compare") else tr("Ask %@", f.firstName), ::yes, m, busy = busy)
        }
        val frame = Modifier.fillMaxWidth().padding(horizontal = Space.edge, vertical = Space.m).navigationBarsPadding()
        if (largeText) Column(frame, verticalArrangement = Arrangement.spacedBy(Space.s)) { buttons(Modifier.fillMaxWidth()) }
        else Row(frame, horizontalArrangement = Arrangement.spacedBy(Space.m)) { buttons(Modifier.weight(1f)) }
    }
    if (asksPremium) PremiumQuestion(nav) { asksPremium = false }
}

@Composable
private fun Small(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.muted)

/** They stopped following, blocked or deleted their account, or were removed. */
@Composable
internal fun Gone(nav: Navigator) = Middle {
    EmptyState(Icons.Rounded.PersonOff, tr("Not available"), tr("You two aren't connected any more."), action = tr("Go back"), onAction = { nav.back() })
}
