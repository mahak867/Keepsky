package app.keepsky.ui.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsky.core.feed.FeedAuthor
import app.keepsky.core.feed.FeedAvailability
import app.keepsky.core.feed.FeedModel
import app.keepsky.core.feed.FeedProblem
import app.keepsky.core.friends.FriendsList
import app.keepsky.core.friends.FriendsModel
import app.keepsky.core.friends.FriendsState
import app.keepsky.core.i18n.tr
import app.keepsky.core.plan.PlanModel
import app.keepsky.core.plan.PlanState
import app.keepsky.core.plan.PremiumFeature
import app.keepsky.ui.feed.Avatar
import app.keepsky.ui.feed.ConfirmDialog
import app.keepsky.ui.feed.FeedActions
import app.keepsky.ui.feed.FeedFrame
import app.keepsky.ui.feed.FeedTrouble
import app.keepsky.ui.feed.JoinFor
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.SampleBadge
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.Skeleton
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Space

// What the friends screens share.

/** The friends of the feed account. The app provides the real ones next to the feed. */
val LocalFriends = staticCompositionLocalOf<FriendsModel> { error("No friends") }

/**
 * A friends screen: its bar, and [content] once there is a list. Until then it says what is missing and offers the one
 * thing to do about it.
 */
@Composable
internal fun FriendsPage(
    title: String, feed: FeedModel, plan: PlanModel, nav: Navigator, actionsInBar: @Composable (FeedActions) -> Unit = {},
    content: @Composable (FriendsList, FriendsState, FeedActions) -> Unit,
) {
    val friends = LocalFriends.current
    val state by friends.state.collectAsState()
    val on by feed.state.collectAsState()
    val premium by plan.state.collectAsState()
    // Again when Premium was just bought, as the server then lets this account ask.
    LaunchedEffect(friends, on.account?.id, premium.premium) { if (on.account != null) friends.refresh() }
    FeedFrame(feed, nav) { actions ->
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            ScreenBar(title, { nav.back() }, Modifier.widthIn(max = Space.reading)) {
                if (on.availability == FeedAvailability.Sample) SampleBadge(Modifier.padding(end = Space.s))
                actionsInBar(actions)
            }
            val list = state.list
            val problem = state.problem
            when {
                on.availability == FeedAvailability.NotConfigured -> Middle {
                    EmptyState(Icons.Rounded.Dns, tr("Connect with your friends"), tr("Friends need a Keepsky server. Add its address in Settings."), action = tr("Add the address"), onAction = { nav.open(Screen.Server) })
                }
                on.availability == FeedAvailability.TurnedOff -> Middle {
                    EmptyState(Icons.Rounded.Dns, tr("Connect with your friends"), tr("The flight feed isn't turned on."), action = tr("Try again"), onAction = feed::refresh)
                }
                on.account == null && on.availability != FeedAvailability.Checking -> Middle {
                    EmptyState(
                        Icons.Rounded.Group, tr("Connect with your friends"),
                        tr("Send a link, and compare how far you've both flown. First, pick the name your friends will see."),
                        action = tr("Pick your name"), onAction = { actions.join.run(JoinFor.Other) { friends.refresh() } },
                    )
                }
                list != null -> content(list, state, actions)
                problem != null && !state.loading -> Middle { Trouble(problem, on.online, friends::refresh) }
                else -> Loading()
            }
        }
    }
}

@Composable
internal fun Middle(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.Center) { content() }

@Composable
internal fun Trouble(problem: FeedProblem, online: Boolean, onRetry: () -> Unit) {
    if (!online || problem.kind == FeedProblem.Kind.Offline) EmptyState(Icons.Rounded.CloudOff, tr("You're offline"), tr("Connect to see your friends."), action = tr("Try again"), onAction = onRetry)
    else FeedTrouble(problem, online, onRetry)
}

@Composable
private fun Loading() = Column(Modifier.widthIn(max = Space.reading).fillMaxWidth().padding(horizontal = Space.edge).semantics { contentDescription = tr("Loading your friends") }) {
    repeat(5) {
        Row(Modifier.padding(vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
            Skeleton(Modifier.size(46.dp), Corner.pill)
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                Skeleton(Modifier.size(130.dp, 14.dp))
                Skeleton(Modifier.size(190.dp, 12.dp))
            }
        }
    }
}

/** What is on show may have changed since, and why. */
@Composable
internal fun Behind(state: FriendsState, online: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val problem = state.problem
    when {
        !online && (state.stale || problem != null) -> Notice(tr("You're offline. This may be out of date."), modifier, offline = true)
        problem != null -> Notice(tr("Couldn't refresh. %@", problem.message), modifier, action = tr("Try again"), onAction = onRetry)
    }
}

/** Picture, name and one line under it. */
@Composable
internal fun FriendLine(author: FeedAuthor, line: String, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    Row(modifier.heightIn(min = 68.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
        Avatar(author, 46.dp)
        Column(Modifier.weight(1f, fill = false).padding(vertical = Space.s)) {
            Text(author.displayName, style = MaterialTheme.typography.titleMedium, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodyMedium, color = c.muted)
        }
    }
}

/** A lock and one sentence on who sees what. */
@Composable
internal fun PrivacyLine(text: String, modifier: Modifier = Modifier) = Line(Icons.Rounded.Lock, text, Keepsky.colors.muted, Keepsky.colors.muted, modifier)

@Composable
internal fun DoneLine(text: String, modifier: Modifier = Modifier) =
    Line(Icons.Rounded.CheckCircle, text, Keepsky.colors.ok, Keepsky.colors.ink, modifier.semantics { liveRegion = LiveRegionMode.Polite })

@Composable
private fun Line(icon: ImageVector, text: String, tint: Color, ink: Color, modifier: Modifier) = Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Icon(icon, null, Modifier.padding(top = 1.dp).size(18.dp), tint = tint)
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = ink)
}

/** A list of what is shared or not, each with its mark, so the colour isn't the only sign. */
@Composable
internal fun Shared(title: String, icon: ImageVector, tint: Color, lines: List<String>, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = c.ink)
        lines.forEach { Line(icon, it, tint, c.ink, Modifier) }
    }
}

/** What both see once both said yes. */
internal val sharedByComparing: List<String>
    get() = listOf(tr("Flights, distance and hours"), tr("How many countries and airports"), tr("Your longest flight's distance"), tr("The names of countries you've both flown to"))

internal val neverShared: List<String>
    get() = listOf(tr("Your flights, dates or seats"), tr("Trips you have coming up"), tr("Where you are now"))

/** Whether this account may start a comparison. The server decides; a plan it just confirmed counts at once. */
internal fun mayAsk(list: FriendsList, plan: PlanState): Boolean = list.mayAsk || (plan.enabled && plan.unlocked(PremiumFeature.CompareFriends))

/** Said when someone without Premium wants to start one. */
@Composable
internal fun PremiumQuestion(nav: Navigator, onClose: () -> Unit) = ConfirmDialog(
    tr("Comparing is part of Keepsky Premium"), tr("Only the person who asks needs it. If a friend asks you, saying yes is free."),
    tr("See Premium"), onClose, dismiss = tr("Not now"), danger = false,
) {
    onClose()
    nav.open(Screen.Premium)
}
