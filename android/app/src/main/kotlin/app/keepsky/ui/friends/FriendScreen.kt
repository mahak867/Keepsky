package app.keepsky.ui.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsky.core.feed.FeedModel
import app.keepsky.core.friends.Comparing
import app.keepsky.core.friends.Friend
import app.keepsky.core.i18n.tr
import app.keepsky.core.plan.PlanModel
import app.keepsky.ui.feed.Avatar
import app.keepsky.ui.feed.ConfirmDialog
import app.keepsky.ui.feed.FeedActions
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.SwitchRow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

/** One friend: whether you compare, what they can see, and the way to end it. */
@Composable
fun FriendScreen(id: String, feed: FeedModel, plan: PlanModel, nav: Navigator) = FriendsPage(tr("Friend"), feed, plan, nav) { list, state, actions ->
    val friends = LocalFriends.current
    val on by feed.state.collectAsState()
    val premium by plan.state.collectAsState()
    val c = Keepsky.colors
    val f = state.friend(id) ?: return@FriendsPage Gone(nav)
    var asksPremium by remember { mutableStateOf(false) }
    var stops by remember { mutableStateOf(false) }
    var removes by remember { mutableStateOf(false) }
    val shares = f.comparing == Comparing.On || f.comparing == Comparing.Asked

    Column(
        Modifier.widthIn(max = Space.reading).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.edge).padding(bottom = Space.xl).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(Space.l),
    ) {
        Behind(state, on.online, friends::refresh)
        Column(Modifier.fillMaxWidth().padding(vertical = Space.s), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m)) {
            Avatar(f.author, 96.dp)
            Text(f.displayName, Modifier.semantics { heading() }, style = Keepsky.type.title, color = c.ink, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (f.comparing == Comparing.Asks) KeepskyCard {
            Text(tr("Wants to compare with you"), color = c.ink)
            PrimaryButton(tr("Look at what %@ asks", f.firstName), { nav.open(Screen.Agree(id)) }, Modifier.fillMaxWidth())
        } else RowGroup {
            if (f.comparing == Comparing.On) LinkRow(tr("You and %@", f.firstName), { nav.open(Screen.Compare(id)) })
            SwitchRow(
                tr("Share my totals"), shares,
                { wants ->
                    when {
                        !wants -> stops = true
                        mayAsk(list, premium) -> nav.open(Screen.Agree(id))
                        premium.enabled -> asksPremium = true
                        else -> actions.say(tr("Starting a comparison is part of Keepsky Premium."))
                    }
                },
                detail = when (f.comparing) {
                    Comparing.On -> tr("Comparing")
                    Comparing.Asked -> tr("Waiting for %@ to say yes", f.firstName)
                    else -> tr("Off. Turn it on to compare with %@.", f.firstName)
                },
            )
        }
        KeepskyCard {
            Shared(tr("%@ sees", f.firstName), Icons.Rounded.Check, c.ok, listOf(tr("Your name, picture, profile and posts in the feed")) + if (f.comparing == Comparing.On) sharedByComparing else emptyList())
            Shared(tr("Comparing never shares"), Icons.Rounded.Close, c.muted, neverShared, Modifier.padding(top = Space.s))
        }
        RowGroup {
            LinkRow(tr("See %@'s profile", f.firstName), { actions.openProfile(id) }, icon = Icons.Rounded.Person)
            LinkRow(tr("Remove %@", f.firstName), { removes = true }, icon = Icons.Rounded.PersonRemove, tint = c.bad, arrow = false)
        }
    }
    if (asksPremium) PremiumQuestion(nav) { asksPremium = false }
    if (stops) StopQuestion(f, actions, { stops = false })
    if (removes) RemoveQuestion(f, actions, { removes = false }) { nav.back() }
}

/** Taking a question back needs no "are you sure"; ending what both agreed to does. */
@Composable
internal fun StopQuestion(f: Friend, actions: FeedActions, onClose: () -> Unit, onDone: () -> Unit = {}) {
    val friends = LocalFriends.current
    val asked = f.comparing == Comparing.Asked
    ConfirmDialog(
        if (asked) tr("Take it back?") else tr("Stop comparing with %@?", f.firstName),
        if (asked) tr("%@ no longer sees that you asked. You stay connected.", f.firstName) else tr("Neither of you sees the other's totals any more. You stay connected."),
        if (asked) tr("Take it back") else tr("Stop comparing"), onClose,
    ) {
        onClose()
        actions.run(then = onDone) { friends.stop(f.id) }
    }
}

@Composable
internal fun RemoveQuestion(f: Friend, actions: FeedActions, onClose: () -> Unit, onDone: () -> Unit) {
    val friends = LocalFriends.current
    ConfirmDialog(tr("Remove %@?", f.firstName), tr("You stop following them, and comparing ends for both of you. They may still follow you in the feed."), tr("Remove"), onClose) {
        onClose()
        actions.run(then = onDone) { friends.remove(f.id) }
    }
}
