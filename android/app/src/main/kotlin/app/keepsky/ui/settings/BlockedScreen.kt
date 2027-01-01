package app.keepsky.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsky.core.feed.FeedAvailability
import app.keepsky.core.feed.FeedModel
import app.keepsky.core.feed.FeedPerson
import app.keepsky.core.i18n.tr
import app.keepsky.ui.feed.Avatar
import app.keepsky.ui.feed.FeedFrame
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.Skeleton
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

/** People you don't want to see, and the way back for each. What went wrong while loading comes as a short message. */
@Composable
fun BlockedScreen(feed: FeedModel, nav: Navigator, modifier: Modifier = Modifier) {
    val state by feed.state.collectAsState()
    var people by remember { mutableStateOf<List<FeedPerson>?>(null) }
    LaunchedEffect(feed, state.account?.id) { people = feed.blocked() }
    FeedFrame(feed, nav, modifier) { actions ->
        SettingsPage(tr("Blocked people"), { nav.back() }, state.availability == FeedAvailability.Sample) {
            val shown = people
            if (shown == null) repeat(3) { Skeleton(Modifier.fillMaxWidth().heightIn(min = 56.dp)) }
            else if (shown.isEmpty()) EmptyState(Icons.Rounded.Block, tr("You haven't blocked anyone."), tr("Block someone from their profile or from a post's menu. You won't see each other's posts or comments."))
            else shown.forEach { person ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(person.author, 46.dp)
                    Text(person.displayName, Modifier.weight(1f).padding(vertical = Space.s), style = MaterialTheme.typography.titleMedium, color = Keepsky.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    PillButton(
                        tr("Unblock"), { actions.run(tr("%@ is unblocked.", person.displayName), { people = people?.minus(person) }) { feed.setBlocked(person.id, false) } },
                        tint = Keepsky.colors.ink, description = tr("Unblock %@", person.displayName),
                    )
                }
            }
        }
    }
}
