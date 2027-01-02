package app.keepsky.ui.premium

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.keepsky.core.i18n.tr
import app.keepsky.core.plan.PlanState
import app.keepsky.core.plan.PremiumFeature
import app.keepsky.ui.kit.Glyph
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Space

val PremiumFeature.title: String
    get() = when (this) {
        PremiumFeature.EarlyWarnings -> tr("Early delay warnings")
        PremiumFeature.PlaneHistory -> tr("Your plane's day")
        PremiumFeature.FullReplays -> tr("Full flight replays")
        PremiumFeature.DetailedStats -> tr("Detailed statistics")
        PremiumFeature.FeedExtras -> tr("Extras in the feed")
        PremiumFeature.CompareFriends -> tr("Compare with friends")
    }

/** What it adds, in one line. */
val PremiumFeature.adds: String
    get() = when (this) {
        PremiumFeature.EarlyWarnings -> tr("Keepsky's own estimate of a delay, and an alert when your plane is running late.")
        PremiumFeature.PlaneHistory -> tr("The earlier flights of the plane coming for you, and whether it's losing time.")
        PremiumFeature.FullReplays -> tr("Every flight you followed live, from gate to gate, in Keepsky on iPhone.")
        PremiumFeature.DetailedStats -> tr("Your delays, on-time share, aircraft and busiest months.")
        PremiumFeature.FeedExtras -> tr("A Premium mark beside your name, if you want it, and up to 100 posts a day instead of 30.")
        PremiumFeature.CompareFriends -> tr("See your distance, flights, countries and airports beside a friend's. Your friend needs no Premium to say yes.")
    }

val PremiumFeature.icon: ImageVector
    get() = when (this) {
        PremiumFeature.EarlyWarnings -> Icons.Rounded.NotificationsActive
        PremiumFeature.PlaneHistory -> Icons.Rounded.Route
        PremiumFeature.FullReplays -> Icons.Rounded.Replay
        PremiumFeature.DetailedStats -> Icons.Rounded.BarChart
        PremiumFeature.FeedExtras -> Icons.Rounded.AutoAwesome
        PremiumFeature.CompareFriends -> Icons.Rounded.Group
    }

/** Says once, quietly, what Premium would add here. Nothing at all while plans are off or the feature is open. */
@Composable
fun PremiumLock(feature: PremiumFeature, plan: PlanState, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    if (plan.unlocked(feature)) return
    val c = Keepsky.colors
    Row(
        modifier.fillMaxWidth().clip(Corner.inner).background(c.raised.copy(alpha = 0.6f)).clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.WorkspacePremium, null, Modifier.size(22.dp), tint = c.sky)
        Column(Modifier.weight(1f)) {
            Text(tr("%@ · Premium", feature.title), style = MaterialTheme.typography.labelLarge, color = c.ink)
            Text(feature.adds, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        Icon(Glyph.Forward, null, Modifier.size(20.dp), tint = c.muted)
    }
}
