package app.keepsky.ui.travel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.travel.ScheduleChange
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import java.time.Instant

/** The times the airline has now against the ones the flight was saved with, and what you may ask for. */
@Composable
fun ScheduleChangeCard(f: Flight, change: ScheduleChange, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    KeepskyCard(modifier) {
        SectionTitle(tr("Your flight changed"))
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(change.headline, style = Keepsky.type.figure, color = c.warn)
            Text(trCount(change.noticeDays, "Noticed %@ day before departure", "Noticed %@ days before departure"), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        }
        if (change.departure != 0) Moved(tr("Departs"), f.departure.airport, f.departure.scheduled, f.departure.best)
        if (change.arrival != 0) Moved(tr("Arrives"), f.arrival.airport, f.arrival.scheduled, f.arrival.best)
        for (r in change.rights(f)) {
            Hairline()
            Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.xs)) {
                Text(r.regime.title, style = MaterialTheme.typography.bodySmall, color = c.muted)
                Text(r.headline, style = MaterialTheme.typography.titleMedium, color = c.ink)
                for (item in r.items) Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Text("•", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                    Text(item, style = MaterialTheme.typography.bodyMedium, color = c.ink)
                }
            }
        }
        Text(
            tr("Compared with the schedule first saved for this flight. The airline may have told you sooner than Keepsky noticed. This is a guide to the published rules, not legal advice."),
            style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Moved(what: String, at: Airport, was: Instant, now: Instant) {
    val c = Keepsky.colors
    fun say(t: Instant) = "${Fmt.day(t, at.zone)} ${Fmt.time(t, at.zone)}"
    FlowRow(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = tr("%@: was %@, now %@", what, say(was), say(now)) }, Arrangement.SpaceBetween) {
        Text(what, Modifier.padding(end = Space.m), style = MaterialTheme.typography.bodyLarge, color = c.ink)
        Column(horizontalAlignment = Alignment.End) {
            Text(say(now), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
            Text(say(was), style = MaterialTheme.typography.bodyMedium.copy(textDecoration = TextDecoration.LineThrough), color = c.muted)
        }
    }
}
