package app.keepsky.ui.update

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.keepsky.core.i18n.tr
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.SwitchRow
import app.keepsky.ui.settings.Group
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Motion
import app.keepsky.ui.theme.Space
import app.keepsky.ui.theme.wash

/** Newer versions of a build that doesn't come from Google Play. */
interface UpdateCenter {
    val state: State<UpdateState>
    /** Whether new versions are put in place on Wi-Fi while the app is closed. */
    val automatic: State<Boolean>
    fun setAutomatic(on: Boolean)
    fun check()
    /** The app came on screen. */
    fun returned() {}
    /** Fetches the new version, checks that it is ours, and has the phone put it in place of this one. */
    fun install()
}

sealed interface UpdateState {
    /** [note] is how the last look went, or null before the first. */
    data class Resting(val note: String? = null) : UpdateState
    data object Looking : UpdateState
    data class Ready(val version: String, val problem: String? = null) : UpdateState
    data class Fetching(val version: String, val share: Float) : UpdateState
    /** The phone has it now, and may ask the person first. */
    data class Installing(val version: String) : UpdateState
}

/** Null in the builds that Google Play keeps up to date. */
val LocalUpdates = staticCompositionLocalOf<UpdateCenter?> { null }

/** True while [UpdateNotice] has something to say. */
@Composable
fun hasUpdateNotice(): Boolean = LocalUpdates.current?.state?.value.let { it is UpdateState.Ready || it is UpdateState.Fetching || it is UpdateState.Installing }

/** At the top of your flights while there is something new, and nowhere to be seen otherwise. */
@Composable
fun UpdateNotice(modifier: Modifier = Modifier) {
    val center = LocalUpdates.current ?: return
    val state by center.state
    val c = Keepsky.colors
    val (title, words) = when (val s = state) {
        is UpdateState.Ready -> tr("A new version is ready") to (s.problem ?: tr("Your flights and settings stay as they are."))
        is UpdateState.Fetching -> tr("Getting the new version") to tr("%@%", (s.share * 100).toInt())
        is UpdateState.Installing -> tr("Installing the new version") to tr("Keepsky closes for a moment. Open it again afterwards.")
        else -> return
    }
    Column(
        modifier.fillMaxWidth().clip(Corner.inner).background(c.wash(c.route)).animateContentSize(Motion.smooth(LocalReduceMotion.current)).padding(start = 14.dp, end = Space.s, top = Space.s, bottom = Space.s)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(22.dp), tint = c.route)
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                Text(words, style = MaterialTheme.typography.bodyMedium, color = if ((state as? UpdateState.Ready)?.problem != null) c.warn else c.muted)
            }
            if (state is UpdateState.Ready) PillButton(tr("Update"), center::install)
        }
        (state as? UpdateState.Fetching)?.let { s ->
            Box(Modifier.fillMaxWidth().padding(end = 6.dp, bottom = 4.dp).height(4.dp).clip(Corner.pill).background(c.line)) { Box(Modifier.fillMaxWidth(s.share.coerceIn(0f, 1f)).fillMaxHeight().background(c.route)) }
        }
    }
}

/** In Settings: which version this is, whether there is a newer one, and whether it may come by itself. */
@Composable
fun UpdateSettings(version: String) {
    val center = LocalUpdates.current ?: return
    val state by center.state
    val automatic by center.automatic
    Group(tr("Test version")) {
        when (val s = state) {
            is UpdateState.Ready -> LinkRow(tr("A new version is ready"), center::install, icon = Icons.Rounded.SystemUpdate, detail = s.problem ?: tr("Tap to update to %@", s.version))
            is UpdateState.Fetching -> LinkRow(tr("Getting the new version"), {}, icon = Icons.Rounded.SystemUpdate, detail = tr("%@%", (s.share * 100).toInt()))
            is UpdateState.Installing -> LinkRow(tr("Installing the new version"), center::install, icon = Icons.Rounded.SystemUpdate, detail = tr("Keepsky closes for a moment. Open it again afterwards."))
            UpdateState.Looking -> LinkRow(tr("Check for a new version"), {}, icon = Icons.Rounded.SystemUpdate, detail = tr("Checking"))
            is UpdateState.Resting -> LinkRow(tr("Check for a new version"), center::check, icon = Icons.Rounded.SystemUpdate, detail = s.note ?: tr("You have %@", version))
        }
        SwitchRow(tr("Update by itself on Wi-Fi"), automatic, center::setAutomatic, detail = tr("While Keepsky is closed. Some phones ask you first."))
    }
}
