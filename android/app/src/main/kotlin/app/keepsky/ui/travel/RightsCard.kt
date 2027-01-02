package app.keepsky.ui.travel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.travel.PassengerRights
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.SoftButton
import app.keepsky.ui.kit.fitWords
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

/** What the airline may owe you, under each set of rules that covers this flight. Nothing at all when none does. */
@Composable
fun RightsCard(f: Flight, modifier: Modifier = Modifier) {
    val findings = remember(f) { PassengerRights.assess(f) }
    if (findings.isEmpty()) return
    val c = Keepsky.colors
    val device = LocalDevice.current
    KeepskyCard(modifier) {
        SectionTitle(tr("Your rights"))
        findings.forEachIndexed { i, finding ->
            if (i > 0) Hairline()
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Space.s)) {
                Text(finding.regime.title, style = MaterialTheme.typography.bodySmall, color = c.muted)
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Icon(if (finding.amount == null) Icons.Rounded.VerifiedUser else Icons.Rounded.Payments, null, Modifier.padding(top = 1.dp).size(22.dp), tint = if (finding.amount == null) c.sky else c.warn)
                    BoxWithConstraints { Text(finding.headline, style = fitWords(finding.headline, Keepsky.type.figure, maxWidth), color = if (finding.amount == null) c.ink else c.warn) }
                }
                for (item in finding.items) Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Text("•", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                    Text(item, style = MaterialTheme.typography.bodyMedium, color = c.ink)
                }
            }
        }
        SoftButton(tr("Share a claim summary"), { device.shareText(PassengerRights.claimSummary(f, findings)) }, Modifier.fillMaxWidth(), Icons.Rounded.Share)
        Text(
            tr("Airlines don't owe compensation when the cause was outside their control, such as severe weather or an air traffic control restriction. This is a guide to the published rules, not legal advice."),
            style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
    }
}
