package app.keepsky.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import app.keepsky.core.feed.FeedModel
import app.keepsky.core.feed.FeedServer
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.i18n.tr
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.Field
import app.keepsky.ui.kit.IconTap
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import kotlinx.coroutines.launch

/** The address of the Keepsky server behind the feed. It is asked who it is before the app moves there. */
@Composable
fun ServerScreen(flights: FlightsModel, feed: FeedModel, nav: Navigator) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val state by flights.state.collectAsState()
    val kept = state.settings.serverUrl
    var url by rememberSaveable { mutableStateOf(kept) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun save() {
        if (busy || url.isBlank()) return
        focus.clearFocus()
        // Most people type a host and leave the rest to the app.
        val whole = if ("://" in url) url else "https://$url"
        busy = true
        problem = null
        scope.launch {
            val refused = feed.checkServer(whole)
            busy = false
            if (refused == null) {
                url = FeedServer.clean(whole).orEmpty()
                flights.updateSettings { it.copy(serverUrl = url) }
                device.tap(Device.Tap.Success)
                nav.back()
            } else {
                problem = refused.message
                device.tap(Device.Tap.Warning)
            }
        }
    }

    SettingsPage(tr("Server"), nav) {
        Text(
            tr("The feed, linked devices and Premium live on a Keepsky server. Leave this alone unless someone gave you an address for another one."),
            Modifier.padding(horizontal = Space.xs), style = MaterialTheme.typography.bodyMedium, color = c.muted,
        )
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            Field(
                tr("Server address"), url, { typed -> url = typed.filterNot(Char::isWhitespace).take(200); problem = null }, hint = "https://", problem = problem,
                options = KeyboardOptions(autoCorrect = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { save() }),
                trailing = if (url.isEmpty()) null else { { IconTap(Icons.Rounded.Close, tr("Clear"), { url = ""; problem = null }, tint = c.muted) } },
            )
            PrimaryButton(tr("Check and save"), ::save, Modifier.fillMaxWidth(), enabled = url.isNotBlank(), busy = busy)
            if (kept.isNotBlank()) SoftButton(tr("Use the app's own server"), { flights.updateSettings { it.copy(serverUrl = "") }; nav.back() }, Modifier.fillMaxWidth())
            Text(
                tr("Each server has its own accounts. Your flights stay on this phone when you change it."),
                Modifier.padding(horizontal = Space.xs), style = MaterialTheme.typography.bodySmall, color = c.muted,
            )
        }
    }
}
