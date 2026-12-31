package app.keepsky.ui.friends

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.keepsky.core.feed.FeedAvailability
import app.keepsky.core.feed.FeedException
import app.keepsky.core.feed.FeedModel
import app.keepsky.core.flight.Fmt
import app.keepsky.core.friends.FriendInvite
import app.keepsky.core.friends.FriendRules
import app.keepsky.core.friends.InvitePerson
import app.keepsky.core.friends.InviteQr
import app.keepsky.core.i18n.tr
import app.keepsky.core.plan.PlanModel
import app.keepsky.ui.feed.TextBox
import app.keepsky.ui.feed.TextLink
import app.keepsky.ui.feed.largeText
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.Skeleton
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.KeepskyColors
import app.keepsky.ui.theme.LocalColors
import app.keepsky.ui.theme.LocalLook
import app.keepsky.ui.theme.Space
import app.keepsky.ui.theme.hero
import kotlinx.coroutines.launch
import java.time.ZoneId
import kotlin.math.floor

/** The colours of the iPhone's routes card. In the black look only the last one stays, as light in its corner. */
internal val routesCard = listOf(Color(0xFF0D1A33), Color(0xFF16356F), Color(0xFF2A5AA8))
/** Words on that card. On the whole blue of the light look, grey ones need to be paler. */
internal val onRoutesCard: KeepskyColors
    @Composable get() = if (LocalLook.current) KeepskyColors.Dark else KeepskyColors.Dark.copy(muted = Color(0xFFD5DEEC), route = Color(0xFFCFE1FB), sky = Color(0xFFCFE1FB))

/** Ways to connect: a code to scan, a link to send, or a friend's code to type. Nobody is added until its owner says yes. */
@Composable
fun ConnectScreen(feed: FeedModel, plan: PlanModel, nav: Navigator) = FriendsPage(tr("Connect"), feed, plan, nav) { list, state, actions ->
    val friends = LocalFriends.current
    val on by feed.state.collectAsState()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf<String?>(null) }
    val invite = list.invite
    fun make() {
        if (busy) return
        busy = true
        scope.launch {
            refused = friends.makeInvite()?.message
            busy = false
        }
    }
    // Once, and only when the server itself said there is none.
    val lacks = invite == null && !state.stale && !state.loading && state.problem == null
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(lacks) {
        if (lacks && !asked) {
            asked = true
            make()
        }
    }
    Column(
        Modifier.widthIn(max = Space.reading).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.edge).padding(bottom = Space.xl).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        val problem = refused ?: state.problem?.message
        when {
            invite != null -> {
                Ticket(invite)
                refused?.let { Notice(it) }
                // A made-up code would only puzzle whoever gets it.
                YourLink(invite, if (on.availability == FeedAvailability.Sample) ({ actions.say(tr("This code is made up. Turn off sample trips in Settings to invite a real friend.")) }) else null)
                PrivacyLine(tr("Your friend sees your name and picture. You say yes before they're added, and then you follow each other in the feed."), Modifier.padding(top = Space.xs))
                TextLink(tr("Make a new link to stop this one"), ::make)
            }
            problem != null && !busy -> Notice(problem, action = tr("Try again"), onAction = { if (state.problem != null || state.stale) friends.refresh() else make() })
            else -> Skeleton(Modifier.fillMaxWidth().height(330.dp).semantics { contentDescription = tr("Making your link") }, Corner.big)
        }
        TheirCode()
    }
}

/** The code as the stub of a boarding pass: the pattern to scan, a tear line, and the letters to type. */
@Composable
private fun Ticket(invite: FriendInvite) = CompositionLocalProvider(LocalColors provides onRoutesCard) {
    val c = Keepsky.colors
    val link = invite.link
    val qr = remember(link) { link?.let(InviteQr::of) }
    Column(Modifier.fillMaxWidth().hero(routesCard).padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Text(if (qr == null) tr("Your friend types this code") else tr("Scan with a phone camera, or type"), Modifier.padding(horizontal = Space.l), style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center)
        if (qr != null) {
            Pattern(qr)
            Canvas(Modifier.fillMaxWidth().height(1.dp)) {
                drawLine(Color.White.copy(alpha = 0.3f), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))
            }
        }
        Text(
            // Large letters break at the dash, not in the middle of a half.
            if (largeText) invite.code.replace("-", "-\n") else invite.code, Modifier.padding(horizontal = Space.l).semantics { contentDescription = FriendRules.spoken(invite.code) },
            style = Keepsky.type.code.copy(letterSpacing = 2.sp), color = c.ink, textAlign = TextAlign.Center,
        )
        val zone = ZoneId.systemDefault()
        Text(tr("Works until %@", "${Fmt.dayYear(invite.expires, zone)}, ${Fmt.time(invite.expires, zone)}"), Modifier.padding(horizontal = Space.l), style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center)
    }
}

/** Dark on white in both looks, with the empty edge that cameras need, and every square a whole number of pixels. */
@Composable
private fun Pattern(qr: InviteQr) = Canvas(Modifier.size(184.dp).semantics { contentDescription = tr("A code your friend can scan with their camera") }) {
    drawRoundRect(Color.White, cornerRadius = CornerRadius(14.dp.toPx()))
    val module = floor(size.width / (qr.size + 8))
    val edge = floor((size.width - module * qr.size) / 2)
    for (y in 0 until qr.size) {
        var x = 0
        while (x < qr.size) {
            val from = x
            while (x < qr.size && qr.isDark(x, y)) x++
            if (x > from) drawRect(Color.Black, Offset(edge + from * module, edge + y * module), Size((x - from) * module, module)) else x++
        }
    }
}

@Composable
private fun YourLink(invite: FriendInvite, instead: (() -> Unit)?) {
    val device = LocalDevice.current
    val link = invite.link
    var copied by remember(invite.code) { mutableStateOf(false) }
    if (link != null) PrimaryButton(tr("Send your link"), { if (instead != null) instead() else device.shareText(link) }, Modifier.fillMaxWidth(), Icons.Rounded.Share)
    SoftButton(if (copied) tr("Copied") else tr("Copy code"), { if (instead != null) instead() else { device.copy(invite.code); device.tap(); copied = true } }, Modifier.fillMaxWidth(), Icons.Rounded.ContentCopy)
}

@Composable
private fun TheirCode() {
    val friends = LocalFriends.current
    val device = LocalDevice.current
    val scope = rememberCoroutineScope()
    var typed by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<InvitePerson?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    val ready = FriendRules.readCode(typed) != null
    fun look() {
        if (!ready || busy) return
        busy = true
        done = null
        scope.launch {
            friends.whoInvites(typed).fold({ found = it; refused = null }) { refused = (it as FeedException).problem.message }
            busy = false
        }
    }
    fun ask(who: InvitePerson) {
        if (busy) return
        busy = true
        val name = FriendRules.firstName(who.person.displayName)
        scope.launch {
            friends.askToConnect(typed).fold({ connected ->
                done = if (connected) tr("You and %@ are connected.", name) else tr("Asked. %@ has to say yes, then you'll see them here.", name)
                device.tap(Device.Tap.Success)
                typed = ""
                found = null
                refused = null
            }) { refused = (it as FeedException).problem.message }
            busy = false
        }
    }
    Column(Modifier.padding(top = Space.m), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Text(tr("Have a friend's code?"), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Keepsky.colors.ink)
        done?.let { DoneLine(it) }
        val who = found
        if (who == null) {
            TextBox(
                typed, { typed = if ('/' in it) it else it.uppercase(); refused = null }, tr("Your friend's code"), hint = tr("8 letters and numbers"), problem = refused, style = Keepsky.type.figure,
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Go), actions = KeyboardActions(onGo = { look() }),
            )
            SoftButton(tr("Connect"), ::look, Modifier.fillMaxWidth(), enabled = ready, busy = busy)
        } else KeepskyCard {
            FriendLine(who.person, if (who.friends) tr("You're connected already") else tr("They say yes, then you follow each other"))
            refused?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.bad) }
            val buttons = @Composable { m: Modifier ->
                SoftButton(if (who.friends) tr("Close") else tr("Not now"), { found = null; refused = null }, m)
                if (!who.friends) PrimaryButton(tr("Ask to connect"), { ask(who) }, m, busy = busy)
            }
            if (largeText) Column(verticalArrangement = Arrangement.spacedBy(Space.s)) { buttons(Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) { buttons(Modifier.weight(1f)) }
        }
    }
}
