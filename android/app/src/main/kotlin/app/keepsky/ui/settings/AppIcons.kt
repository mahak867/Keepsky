package app.keepsky.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.keepsky.core.i18n.tr
import app.keepsky.ui.keepsake.drawIcon
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

/** The icons of the iPhone app. Each is a way in of its own in the manifest: never rename one, a phone remembers which it has. */
enum class AppIcon { Day, Night, Sunrise }

private val corner = RoundedCornerShape(18.dp)

/** Which picture Keepsky has on the home screen. Nothing where the phone can't change it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppIconChoice(modifier: Modifier = Modifier) {
    val device = LocalDevice.current
    val first = device.appIcon ?: return
    var chosen by remember { mutableStateOf(first) }
    val c = Keepsky.colors
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
        Text(tr("App icon"), style = MaterialTheme.typography.bodyLarge, color = c.ink)
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            for (icon in AppIcon.entries) {
                val name = when (icon) { AppIcon.Day -> tr("Default"); AppIcon.Night -> tr("Night"); AppIcon.Sunrise -> tr("Sunrise") }
                val on = icon == chosen
                Column(
                    Modifier.clip(corner).selectable(on, role = Role.RadioButton) { if (!on) { device.appIcon = icon; chosen = icon; device.tap(Device.Tap.Success) } }.padding(Space.xs),
                    Arrangement.spacedBy(Space.xs), Alignment.CenterHorizontally,
                ) {
                    Canvas(Modifier.size(68.dp).clip(corner).border(if (on) 3.dp else 1.dp, if (on) c.route else c.line, corner)) { drawIcon(icon) }
                    Text(name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), color = if (on) c.ink else c.muted)
                }
            }
        }
        Text(tr("The new icon can take a moment to show. If Keepsky stood on your home screen, you may have to put it there again."), style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}
