package app.keepsky.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Sync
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import app.keepsky.core.flight.Fmt
import app.keepsky.core.friends.InviteQr
import app.keepsky.core.i18n.tr
import app.keepsky.core.server.SyncKey
import app.keepsky.core.server.DeviceSyncModel
import app.keepsky.core.server.DeviceSyncState
import app.keepsky.ui.feed.ConfirmDialog
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.Field
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.settings.SettingsPage
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import kotlinx.coroutines.launch

/** The same flights on your own phones and tablets, iPhones included, held together by one key that only they have. */
@Composable
fun SyncScreen(nav: Navigator) {
    val sync = LocalSharing.current.sync
    val state by sync.state.collectAsState()
    SettingsPage(tr("Your devices"), nav) {
        val key = state.key
        when {
            !state.loaded -> Unit
            key != null -> Syncing(key, state, sync)
            state.available -> Start(state, sync)
            else -> EmptyState(
                Icons.Rounded.Devices, tr("Not available yet"), tr("Sharing your flights between your own devices needs a Keepsky server, and none is set up in this app. Your flights are kept on this phone."),
                action = tr("Back"), onAction = { nav.back() },
            )
        }
    }
}

@Composable
private fun Promise() = Column(Modifier.padding(horizontal = Space.xs), verticalArrangement = Arrangement.spacedBy(Space.m)) {
    val c = Keepsky.colors
    Point(Icons.Rounded.Devices, c.sky, tr("Devices with the same key share your flights and settings. An iPhone finds this under Settings, Sync and email import."))
    Point(Icons.Rounded.Key, c.warn, tr("Anyone with the key can read and change them, so share it only between your own devices."))
    Point(Icons.Rounded.Lock, c.ok, tr("Everything is encrypted on the device first: the server stores only ciphertext and never sees the key."))
}

@Composable
private fun Start(state: DeviceSyncState, sync: DeviceSyncModel) {
    val c = Keepsky.colors
    val scope = rememberCoroutineScope()
    val device = LocalDevice.current
    val focus = LocalFocusManager.current
    var joining by rememberSaveable { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var refused by remember { mutableStateOf(false) }
    var noCode by remember { mutableStateOf(false) }
    fun join() {
        focus.clearFocus()
        noCode = false
        scope.launch {
            refused = !sync.join(typed)
            device.tap(if (refused) Device.Tap.Warning else Device.Tap.Success)
            if (!refused) sync.syncNow()
        }
    }
    Promise()
    state.problem?.let { Notice(it) }
    PrimaryButton(tr("Create a sync key"), { scope.launch { sync.createKey(); device.tap(Device.Tap.Success); sync.syncNow() } }, Modifier.fillMaxWidth(), Icons.Rounded.Key)
    if (!joining) SoftButton(tr("Join with a key from another device"), { joining = true }, Modifier.fillMaxWidth())
    else KeepskyCard {
        SectionTitle(tr("Join with a key from another device"))
        Text(tr("Take a picture of the QR code on your other device, or copy its key and paste it here."), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        SoftButton(tr("Scan QR code"), {
            device.photographCode { codes ->
                val key = codes?.firstOrNull { SyncKey.read(it) != null }
                noCode = key == null
                if (key != null) { typed = key; join() } else device.tap(Device.Tap.Warning)
            }
        }, Modifier.fillMaxWidth(), Icons.Rounded.QrCodeScanner)
        if (noCode) Notice(tr("No sync key was found in the picture. Hold the phone closer, so that the code fills it, or paste the key."))
        Field(
            tr("Sync key"), typed, { typed = it.take(200); refused = false }, hint = "CS1-", problem = if (refused) tr("That isn't a Keepsky sync key. Copy it again from the other device.") else null,
            options = KeyboardOptions(autoCorrect = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { if (typed.isNotBlank()) join() }),
        )
        PrimaryButton(tr("Join"), ::join, Modifier.fillMaxWidth(), enabled = typed.isNotBlank())
    }
}

@Composable
private fun Syncing(key: String, state: DeviceSyncState, sync: DeviceSyncModel) {
    val c = Keepsky.colors
    val scope = rememberCoroutineScope()
    val device = LocalDevice.current
    val now by rememberNow(30_000)
    var copied by remember { mutableStateOf(false) }
    var asks by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }

    KeepskyCard {
        SectionTitle(tr("This phone is syncing"))
        val last = state.lastSync
        Text(
            when { state.syncing -> tr("Syncing…"); last != null -> tr("Last synced %@", Fmt.ago(last, now)); else -> tr("Not synced yet") },
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Keepsky.type.figure, color = c.ink,
        )
        state.problem?.let { Notice(it) }
        if (!state.available) Notice(tr("There is no Keepsky server set up in this app now, so nothing is being synced."))
        SoftButton(tr("Sync now"), { scope.launch { sync.syncNow() } }, Modifier.fillMaxWidth(), Icons.Rounded.Sync, enabled = state.available, busy = state.syncing)
    }
    KeepskyCard {
        SectionTitle(tr("Add another device"))
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m), Alignment.CenterHorizontally) {
            remember(key) { InviteQr.of(key) }?.let { QrPattern(it, tr("QR code of your sync key")) }
            Text(tr("Scan it from Keepsky on your other device, or copy the key and paste it there."), style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center)
            SelectionContainer { Text(key, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = c.ink, textAlign = TextAlign.Center) }
        }
        SoftButton(if (copied) tr("Copied") else tr("Copy key"), { device.copy(key); device.tap(); copied = true }, Modifier.fillMaxWidth(), Icons.Rounded.ContentCopy)
    }
    Promise()
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        SoftButton(tr("Stop syncing on this device"), { asks = "leave" }, Modifier.fillMaxWidth(), tint = c.bad)
        SoftButton(tr("Delete my data from the server"), { asks = "delete" }, Modifier.fillMaxWidth(), enabled = state.available, busy = deleting, tint = c.bad)
    }
    when (asks) {
        "leave" -> ConfirmDialog(
            tr("Stop syncing on this device?"), tr("Your flights stay on this device and your other devices keep syncing. To join again, scan or paste the key."), tr("Stop syncing"), { asks = null },
        ) { asks = null; scope.launch { sync.leave() } }
        "delete" -> ConfirmDialog(
            tr("Delete everything on the server?"), tr("This removes the synced flights, checked flights and waiting emails for this key. Flights on your devices stay."), tr("Delete from server"), { asks = null },
        ) {
            asks = null
            deleting = true
            scope.launch { try { device.tap(if (sync.deleteFromServer()) Device.Tap.Success else Device.Tap.Warning) } finally { deleting = false } }
        }
    }
}
