package app.keepsky.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.keepsky.core.feed.FeedAvailability
import app.keepsky.core.feed.FeedModel
import app.keepsky.core.feed.FeedText
import app.keepsky.core.feed.LinkCode
import app.keepsky.core.feed.LinkedDevice
import app.keepsky.core.i18n.Languages
import app.keepsky.core.i18n.tr
import app.keepsky.ui.feed.ConfirmDialog
import app.keepsky.ui.feed.FeedActions
import app.keepsky.ui.feed.FeedFrame
import app.keepsky.ui.feed.LinkCodeEntry
import app.keepsky.ui.feed.TextLink
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.Skeleton
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/** One feed account on several devices: a code from here, a code from there, and the list of who is in. */
@Composable
fun DevicesScreen(feed: FeedModel, nav: Navigator, modifier: Modifier = Modifier) {
    val state by feed.state.collectAsState()
    val account = state.account
    FeedFrame(feed, nav, modifier) { actions ->
        SettingsPage(tr("Devices"), { nav.back() }, state.availability == FeedAvailability.Sample) {
            if (account != null) {
                Text(tr("Use %@ on another phone or tablet too. Your flights stay on each device; only the feed is shared.", account.displayName), style = MaterialTheme.typography.bodyLarge, color = Keepsky.colors.muted)
                CodeCard(feed)
                Linked(feed, actions, account.id)
            }
            EnterCode(feed, actions, hasAccount = account != null)
        }
    }
}

@Composable
private fun CodeCard(feed: FeedModel) {
    val c = Keepsky.colors
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf<LinkCode?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf<String?>(null) }
    val now by rememberNow()
    fun make() {
        busy = true
        refused = null
        scope.launch {
            feed.makeLinkCode().fold({ code = it }, { refused = it.message })
            busy = false
        }
    }
    val shown = code
    val left = shown?.let { Duration.between(now, Instant.ofEpochMilli(it.expiresAt.toLong())) }
    KeepskyCard {
        if (shown == null || left == null || left.isNegative || left.isZero) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Key, null, Modifier.size(22.dp), tint = c.sky)
                Text(
                    if (shown == null) tr("Make a code here, then type it on the other device. It works once, for a few minutes.") else tr("That code has run out. Make a new one."),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.ink,
                )
            }
            refused?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.bad) }
            PrimaryButton(if (shown == null) tr("Show a code") else tr("Make a new code"), ::make, Modifier.fillMaxWidth(), busy = busy)
        } else ShownCode(shown.code, left, onNew = ::make)
    }
}

@Composable
private fun ShownCode(code: String, left: Duration, onNew: () -> Unit) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    var copied by remember(code) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Text(
            // In fours: the eye carries four letters across to another screen, not eight.
            code.chunked(4).joinToString(" "), Modifier.padding(top = Space.s).semantics { contentDescription = code.toList().joinToString(" ") },
            style = Keepsky.type.hero.copy(letterSpacing = 2.sp), color = c.ink, textAlign = TextAlign.Center,
        )
        val seconds = left.seconds.coerceAtLeast(0)
        val soon = seconds < 60
        Text(
            tr("Works for %@", "%d:%02d".format(Languages.locale, seconds / 60, seconds % 60)), Modifier.clearAndSetSemantics { contentDescription = if (soon) tr("Runs out in less than a minute") else tr("Works for %@ more minutes", seconds / 60) },
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum", fontWeight = if (soon) FontWeight.SemiBold else FontWeight.Normal), color = if (soon) c.warn else c.muted,
        )
        Text(tr("On the other device: Settings, Feed account, Devices, then type it in."), style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center)
        SoftButton(if (copied) tr("Copied") else tr("Copy code"), { device.copy(code); device.tap(); copied = true }, Modifier.fillMaxWidth(), Icons.Rounded.ContentCopy)
        TextLink(tr("Make a new code"), onNew)
    }
}

@Composable
private fun Linked(feed: FeedModel, actions: FeedActions, accountId: String) {
    val c = Keepsky.colors
    var devices by remember(accountId) { mutableStateOf<Result<List<LinkedDevice>>?>(null) }
    var asked by remember { mutableStateOf(0) }
    var removing by remember { mutableStateOf<LinkedDevice?>(null) }
    val now by rememberNow(60_000)
    LaunchedEffect(accountId, asked) { devices = feed.linkedDevices() }
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Heading(tr("On this account"))
        val list = devices?.getOrNull()
        when {
            list != null -> RowGroup {
                // This phone first, then the newest.
                list.sortedWith(compareByDescending<LinkedDevice> { it.current }.thenByDescending { it.createdAt }).forEach { d ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = Space.l, end = Space.s, top = Space.s, bottom = Space.s), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (d.current) Icons.Rounded.Smartphone else Icons.Rounded.Devices, null, Modifier.size(22.dp), tint = c.sky)
                        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) {
                            Text(d.name.ifEmpty { tr("Unnamed device") }, style = MaterialTheme.typography.bodyLarge, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (d.current) tr("The one you're using") else tr("Added %@##date", FeedText.time(Instant.ofEpochMilli(d.createdAt.toLong()), now)),
                                style = MaterialTheme.typography.bodySmall, color = c.muted,
                            )
                        }
                        if (!d.current) PillButton(tr("Remove"), { removing = d }, tint = c.bad, description = tr("Remove %@", d.name))
                    }
                }
            }
            devices != null -> Notice(devices?.exceptionOrNull()?.message ?: tr("Couldn't load your devices."), action = tr("Try again"), onAction = { devices = null; asked++ })
            else -> Skeleton(Modifier.fillMaxWidth().heightIn(min = 64.dp), Corner.card)
        }
    }
    removing?.let { d ->
        ConfirmDialog(tr("Remove %@?", d.name.ifEmpty { tr("Unnamed device") }), tr("It is signed out of this feed account. Its flights stay on it."), tr("Remove"), { removing = null }) {
            removing = null
            actions.run(then = { asked++ }) { feed.removeDevice(d.id) }
        }
    }
}

@Composable
private fun EnterCode(feed: FeedModel, actions: FeedActions, hasAccount: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
    Heading(tr("Have a code from another device?"))
    Text(
        if (hasAccount) tr("This phone already has a feed account. To use the other device's account here, delete this one first under Feed account.") else tr("This phone then uses the other device's feed account."),
        style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.muted,
    )
    if (!hasAccount) LinkCodeEntry(feed, Modifier.padding(top = Space.xs)) { actions.say(tr("This phone is linked.")) }
}

@Composable
private fun Heading(text: String) = Text(
    text, Modifier.padding(top = Space.s).semantics { heading() }, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Keepsky.colors.muted,
)
