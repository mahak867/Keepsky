package app.keepsky.ui.friends

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsky.core.feed.FeedAuthor
import app.keepsky.core.feed.FeedException
import app.keepsky.core.feed.FeedModel
import app.keepsky.core.feed.FeedProblem
import app.keepsky.core.feed.FeedProblem.Kind
import app.keepsky.core.flight.Fmt
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.friends.Comparing
import app.keepsky.core.friends.FriendComparison
import app.keepsky.core.friends.FriendRules
import app.keepsky.core.friends.FriendTotals
import app.keepsky.core.i18n.sentences
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.plan.PlanModel
import app.keepsky.ui.feed.Avatar
import app.keepsky.ui.feed.MenuItem
import app.keepsky.ui.feed.OverflowMenu
import app.keepsky.ui.feed.largeText
import app.keepsky.ui.kit.ChoiceChip
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.Skeleton
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.LocalColors
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Motion
import app.keepsky.ui.theme.Space
import app.keepsky.ui.theme.hero

/** You and one friend, side by side. Only totals: the server never has either person's flights. */
@Composable
fun CompareScreen(id: String, feed: FeedModel, flights: FlightsModel, plan: PlanModel, nav: Navigator) {
    val friends = LocalFriends.current
    val known by friends.state.collectAsState()
    val on by feed.state.collectAsState()
    val settings by flights.state.collectAsState()
    val miles = settings.settings.useMiles
    val f = known.friend(id)
    var stops by remember { mutableStateOf(false) }
    var removes by remember { mutableStateOf(false) }
    val name = f?.firstName
    FriendsPage(
        if (name == null) tr("Compare") else tr("You and %@", name), feed, plan, nav,
        actionsInBar = { actions ->
            if (f != null) OverflowMenu(
                tr("More"),
                listOfNotNull(
                    MenuItem(tr("See %@'s profile", f.firstName), Icons.Rounded.Person) { actions.openProfile(id) },
                    MenuItem(tr("Remove %@", f.firstName), Icons.Rounded.PersonRemove) { removes = true },
                    MenuItem(tr("Stop comparing"), Icons.Rounded.Close, danger = true) { stops = true }.takeIf { f.comparing == Comparing.On },
                ),
                tint = Keepsky.colors.ink,
            )
        },
    ) { _, _, actions ->
        var comparison by remember(id) { mutableStateOf<FriendComparison?>(null) }
        var problem by remember(id) { mutableStateOf<FeedProblem?>(null) }
        var asked by remember { mutableStateOf(0) }
        LaunchedEffect(id, asked) {
            friends.comparison(id).fold({ comparison = it; problem = null }) { e ->
                problem = (e as FeedException).problem
                // Totals that may no longer be seen don't stay on the screen.
                if (problem?.kind !in setOf(Kind.Offline, Kind.Server, Kind.RateLimited)) comparison = null
            }
        }
        val c = comparison
        val trouble = problem
        Column(
            Modifier.widthIn(max = Space.reading).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.edge).padding(bottom = Space.xl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Space.l),
        ) {
            when {
                c != null -> {
                    if (trouble != null) Notice(tr("Couldn't refresh. %@", trouble.message), offline = trouble.kind == Kind.Offline, action = tr("Try again"), onAction = { asked++ })
                    Sides(c, FeedAuthor(on.account?.id ?: "me", on.account?.displayName ?: tr("You##tab")), miles)
                }
                trouble?.kind == Kind.Refused -> EmptyState(Icons.Rounded.Group, tr("Not available"), trouble.message, action = tr("Go back"), onAction = { nav.back() })
                trouble != null -> Trouble(trouble, on.online) { asked++ }
                else -> Column(Modifier.semantics { contentDescription = tr("Loading the comparison") }, verticalArrangement = Arrangement.spacedBy(Space.l)) {
                    Skeleton(Modifier.fillMaxWidth().height(340.dp), Corner.big)
                    Skeleton(Modifier.fillMaxWidth().height(280.dp), Corner.card)
                }
            }
        }
        if (stops && f != null) StopQuestion(f, actions, { stops = false }) { nav.back() }
        if (removes && f != null) RemoveQuestion(f, actions, { removes = false }) {
            nav.back()
            // Nor is there anything left to see on the friend's own screen.
            if (nav.top == Screen.Friend(id)) nav.back()
        }
    }
}

@Composable
private fun Sides(c: FriendComparison, me: FeedAuthor, miles: Boolean) {
    var year by rememberSaveable { mutableStateOf(false) }
    val name = FriendRules.firstName(c.friend.displayName)
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        ChoiceChip(tr("All time"), !year, { year = false })
        ChoiceChip(c.year.toString(), year, { year = true })
    }
    val mine = if (year) c.me.year else c.me.all
    val theirs = if (year) c.them.year else c.them.all
    if (mine == null || theirs == null) KeepskyCard {
        Text(
            if (mine == null) tr("You haven't opened Keepsky in %@ yet, so there's nothing to compare for this year.", c.year)
            else tr("%@ hasn't opened Keepsky in %@ yet, so there's nothing to compare for this year.", name, c.year),
            style = MaterialTheme.typography.bodyLarge, color = Keepsky.colors.ink,
        )
    } else {
        Around(mine, theirs, me, c.friend, name, miles)
        KeepskyCard {
            SectionTitle(tr("Side by side"))
            val number = { n: Int -> Fmt.number(n.toDouble()) }
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Wings(tr("Flights"), mine.flights, theirs.flights, name, number)
                Wings(tr("Hours in the air"), mine.hours, theirs.hours, name, number)
                Wings(tr("Countries"), mine.countries, theirs.countries, name, number)
                Wings(tr("Airports"), mine.airports, theirs.airports, name, number)
                Wings(tr("Longest flight"), mine.longestKm, theirs.longestKm, name) { Fmt.distance(it.toDouble(), miles) }
            }
        }
    }
    if (c.bothBeenTo.isNotEmpty()) KeepskyCard {
        SectionTitle(trCount(c.bothBeenTo.size, "%@ country you've both flown to", "%@ countries you've both flown to"))
        Text(c.bothBeenTo.joinToString(", "), style = MaterialTheme.typography.bodyLarge, color = Keepsky.colors.ink)
    }
    PrivacyLine(tr("%@ sees this same page and nothing more. Either of you can stop at any time.", name))
}

/** Both distances around one Earth, and what they come to. */
@Composable
private fun Around(mine: FriendTotals, theirs: FriendTotals, me: FeedAuthor, friend: FeedAuthor, name: String, miles: Boolean) = CompositionLocalProvider(LocalColors provides onRoutesCard) {
    val c = Keepsky.colors
    Column(Modifier.fillMaxWidth().hero(routesCard).padding(vertical = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Orbits(mine.km, theirs.km, c.mapLine, c.sky, Modifier.padding(horizontal = Space.xs))
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Space.l)) {
            // The one large figure, as large as two of them side by side can be.
            val style = if (maxWidth >= 340.dp) Keepsky.type.time else Keepsky.type.figure
            val both = @Composable { m: Modifier ->
                Side(tr("You##tab"), me, mine, c.mapLine, if (largeText) Keepsky.type.time else style, miles, m)
                Side(name, friend, theirs, c.sky, if (largeText) Keepsky.type.time else style, miles, m)
            }
            if (largeText) Column(verticalArrangement = Arrangement.spacedBy(Space.l)) { both(Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(Space.l)) { both(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Side(title: String, who: FeedAuthor, t: FriendTotals, tint: Color, figure: TextStyle, miles: Boolean, modifier: Modifier) {
    val c = Keepsky.colors
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
            Avatar(who, 28.dp)
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(Fmt.distance(t.km.toDouble(), miles), style = figure.copy(fontFeatureSettings = "tnum"), color = tint, maxLines = 1, softWrap = false)
        Text(FriendRules.laps(t.km), style = MaterialTheme.typography.bodyMedium, color = c.muted)
    }
}

/** Two bars that grow from the middle: yours to the left, theirs to the right. */
@Composable
private fun Wings(label: String, a: Int, b: Int, name: String, show: (Int) -> String) {
    val c = Keepsky.colors
    val most = maxOf(a, b, 1).toFloat()
    val values = @Composable {
        val style = Keepsky.type.small.copy(fontFeatureSettings = "tnum")
        Text(show(a), style = style, color = c.ink, maxLines = 1)
        Text(show(b), style = style, color = c.ink, maxLines = 1)
    }
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = sentences(listOf(label, tr("You: %@. %@: %@.", show(a), name, show(b)))) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = c.muted)
            if (!largeText) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { values() }
        }
        if (largeText) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { values() }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            Wing(a / most, c.mapLine, Alignment.CenterEnd, Modifier.weight(1f))
            Wing(b / most, c.sky, Alignment.CenterStart, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Wing(share: Float, tint: Color, from: Alignment, modifier: Modifier) {
    val c = Keepsky.colors
    val shown by animateFloatAsState(share.coerceIn(0f, 1f), Motion.smooth(LocalReduceMotion.current))
    Box(modifier.height(6.dp).clip(Corner.pill).background(c.raised), contentAlignment = from) {
        Box(Modifier.fillMaxWidth(shown).fillMaxHeight().clip(Corner.pill).background(tint))
    }
}
