package app.keepsky.ui.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Fmt
import app.keepsky.core.friends.InviteQr
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.server.LivePage
import app.keepsky.core.server.LivePreview
import app.keepsky.core.server.LiveSummary
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.RouteArc
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.settings.SettingsPage
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import app.keepsky.ui.travel.Hairline
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** One flight as a page in the browser for the people who wait for you: make it, send its link, end it. */
@Composable
fun LivePageScreen(id: String, flights: FlightsModel, nav: Navigator) {
    val pages = LocalSharing.current.pages
    val device = LocalDevice.current
    val scope = rememberCoroutineScope()
    val now by rememberNow(30_000)
    val state by flights.state.collectAsState()
    val live by pages.state.collectAsState()
    var busy by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun run(what: String, done: Device.Tap? = Device.Tap.Success, call: suspend () -> String?) {
        if (busy != null) return
        busy = what
        problem = null
        scope.launch {
            try {
                problem = call()
                device.tap(if (problem == null) done ?: Device.Tap.Light else Device.Tap.Warning)
            } finally {
                busy = null
            }
        }
    }

    SettingsPage(tr("Live page"), nav) {
        val f = state.find(id)
        if (f == null) {
            if (state.loaded) EmptyState(Icons.Rounded.FlightTakeoff, tr("Flight removed"), tr("Its live page ends too."), action = tr("Back"), onAction = { nav.back() })
            return@SettingsPage
        }
        val page = live.page(id, now)
        val summary = remember(f, now, state.settings.useMiles) { LivePreview.of(LiveSummary.of(f, now, state.settings.useMiles)) }
        if (page != null) {
            Running(f, page, now)
            problem?.let { Problem(it) }
            Preview(tr("What the page shows now"), summary, live.lastSent[page.id], now, sending = busy == "send") { run("send", null) { pages.send(f) } }
            SoftButton(tr("Stop sharing"), { run("stop") { pages.stop(id) } }, Modifier.fillMaxWidth(), Icons.Rounded.StopCircle, enabled = busy == null || busy == "stop", busy = busy == "stop", tint = Keepsky.colors.bad)
        } else {
            val why = if (!live.available) tr("Live pages need a Keepsky server.") else LivePage.unavailable(f, now)
            Route(f, now)
            About(f)
            if (why != null) Notice(why, tint = Keepsky.colors.muted) else {
                problem?.let { Problem(it) }
                PrimaryButton(tr("Create live page"), { run("start") { pages.start(f) } }, Modifier.fillMaxWidth(), Icons.Rounded.Podcasts, busy = busy == "start")
                Preview(tr("What the page will show"), summary, null, now, sending = false, onSend = null)
            }
        }
        if (page != null) About(f)
    }
}

@Composable
private fun Problem(text: String) = Notice(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite })

/** The line of the flight, as it stands on the page. */
@Composable
internal fun Route(f: Flight, now: Instant, size: TextStyle = Keepsky.type.time) {
    val c = Keepsky.colors
    val off = f.phase == FlightPhase.Cancelled
    val arc = @Composable { m: Modifier ->
        RouteArc(FlightClock.gateProgress(f, now).toFloat(), if (off) c.muted else c.route, c.ink.takeIf { !off }, m, hollow = FlightClock.phase(f, now) == FlightPhase.EnRoute && !FlightClock.position(f, now).isLive)
    }
    // Large letters leave the line no room between the two, so it goes under them.
    val big = LocalDensity.current.fontScale >= 1.4f
    val style = if (big) Keepsky.type.time else size
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.xs).clearAndSetSemantics { contentDescription = tr("%@, %@ to %@", f.number, f.departure.airport.place, f.arrival.airport.place) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
            Text(f.departure.airport.code, style = style, color = c.ink, maxLines = 1)
            if (big) Spacer(Modifier.weight(1f)) else arc(Modifier.weight(1f))
            Text(f.arrival.airport.code, style = style, color = c.ink, maxLines = 1)
        }
        if (big) arc(Modifier.fillMaxWidth())
    }
}

@Composable
private fun Running(f: Flight, page: LivePage, now: Instant) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    var copied by remember(page.id) { mutableStateOf(false) }
    var code by rememberSaveable(page.id) { mutableStateOf(false) }
    KeepskyCard {
        Row(Modifier.semantics(mergeDescendants = true) { heading() }, horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(c.ok))
            Text(tr("Live now"), style = MaterialTheme.typography.titleMedium, color = c.ink)
        }
        Route(f, now)
        LinkLine(page, copied) { device.copy(page.link); device.tap(); copied = true }
        PrimaryButton(tr("Share link"), { device.shareText(tr("Follow %@ live", f.number) + "\n" + page.link) }, Modifier.fillMaxWidth(), Icons.Rounded.Share)
        val qr = remember(page.link) { InviteQr.of(page.link) }
        if (qr != null) {
            SoftButton(if (code) tr("Hide QR code") else tr("QR code"), { code = !code }, Modifier.fillMaxWidth(), Icons.Rounded.QrCode2)
            if (code) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s), Alignment.CenterHorizontally) {
                QrPattern(qr, tr("QR code of the live page link"), size = 220.dp)
                Text(tr("Anyone who scans this can follow the flight, so show it only to people you'd send the link to."), style = MaterialTheme.typography.bodySmall, color = c.muted, textAlign = TextAlign.Center)
            }
        }
        val zone = ZoneId.systemDefault()
        Text(tr("Ends %@.", "${Fmt.day(page.endsAt, zone)}, ${Fmt.time(page.endsAt, zone)}"), style = MaterialTheme.typography.bodyMedium, color = c.muted)
    }
}

/** The address in short. The rest of it is a key nobody needs to read. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkLine(page: LivePage, copied: Boolean, onCopy: () -> Unit) {
    val c = Keepsky.colors
    val words = @Composable { m: Modifier ->
        Text(page.shortLink, m.semantics { contentDescription = tr("Link to the live page") + ", " + page.shortLink }, style = MaterialTheme.typography.bodyMedium, color = c.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    val copy = @Composable { PillButton(if (copied) tr("Copied") else tr("Copy link"), onCopy, icon = Icons.Rounded.ContentCopy) }
    if (LocalDensity.current.fontScale >= 1.4f) FlowRow(verticalArrangement = Arrangement.Center) { words(Modifier); copy() }
    else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) { words(Modifier.weight(1f)); copy() }
}

/** What the page says, made from the very summary that is sent. */
@Composable
private fun Preview(title: String, preview: LivePreview, sentAt: Instant?, now: Instant, sending: Boolean, onSend: (() -> Unit)?) {
    val c = Keepsky.colors
    val stacked = LocalDensity.current.fontScale >= 1.4f
    KeepskyCard {
        SectionTitle(title)
        val rows = preview.rows + listOfNotNull(sentAt?.let { LivePreview.Row(tr("Last sent"), Fmt.ago(it, now)) })
        rows.forEachIndexed { i, row ->
            if (i > 0) Hairline()
            val value = @Composable { m: Modifier, side: TextAlign ->
                Column(m) {
                    Text(row.value, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, color = c.ink, textAlign = side)
                    if (row.details.isNotEmpty()) Text(row.details.joinToString(" · "), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = side)
                }
            }
            if (stacked) Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(row.label, style = MaterialTheme.typography.bodyMedium, color = c.muted)
                value(Modifier, TextAlign.Start)
            } else Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
                Text(row.label, style = MaterialTheme.typography.bodyLarge, color = c.muted)
                value(Modifier.weight(1f), TextAlign.End)
            }
        }
        if (onSend != null) {
            SoftButton(tr("Send update now"), onSend, Modifier.fillMaxWidth(), busy = sending)
            Text(tr("Keepsky sends the page the flight after each refresh in which it changed. Between updates the page moves the plane on at its last speed and marks it as estimated."), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}

/** What a live page is, what it shows and what stays with you. */
@Composable
private fun About(f: Flight) {
    val c = Keepsky.colors
    KeepskyCard {
        Point(Icons.Rounded.Public, c.sky, tr("Anyone with the link can follow %@ in a web browser, without the app.", f.number))
        Point(Icons.Rounded.Map, c.sky, tr("The page shows the route on a map, the status, gates, delays and when it lands, and updates by itself. The plane is on it while its position is known."))
        Point(Icons.Rounded.Lock, c.ok, tr("The flight is encrypted on this device. The server stores only ciphertext; the key is part of the link."))
        Point(Icons.Rounded.Schedule, c.muted, tr("The page updates when Keepsky refreshes and ends 6 hours after landing. Seat, booking code and notes are never included."))
    }
}

@Composable
internal fun Point(icon: ImageVector, tint: androidx.compose.ui.graphics.Color, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
    Icon(icon, null, Modifier.padding(top = 1.dp).size(20.dp), tint = tint)
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.ink)
}
