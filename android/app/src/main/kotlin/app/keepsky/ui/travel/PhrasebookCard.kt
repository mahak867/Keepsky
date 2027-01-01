package app.keepsky.ui.travel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.TransferWithinAStation
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.keepsky.core.i18n.tr
import app.keepsky.core.travel.Phrasebook
import app.keepsky.core.travel.Phrasebook.Phrase
import app.keepsky.ui.kit.Field
import app.keepsky.ui.kit.IconTap
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

private val Phrase.icon: ImageVector
    get() = when (this) {
        Phrase.Bags -> Icons.Rounded.Luggage
        Phrase.Taxi -> Icons.Rounded.LocalTaxi
        Phrase.Train -> Icons.Rounded.Train
        Phrase.Connection -> Icons.Rounded.TransferWithinAStation
        Phrase.LostBag -> Icons.Rounded.QuestionMark
        Phrase.Thanks -> Icons.Rounded.WavingHand
    }

/** So that a screen reader speaks it in its own language, and Chinese and Japanese get the right letter shapes. */
private fun inLanguage(text: String, language: String) = buildAnnotatedString { withStyle(SpanStyle(localeList = LocaleList(language))) { append(text) } }

/** Six phrases for where you land. A tap shows one as large as the screen, to hold out to someone. */
@Composable
fun PhrasebookCard(language: String, address: String, onAddress: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    var showing by rememberSaveable { mutableStateOf<Phrase?>(null) }
    var typed by rememberSaveable { mutableStateOf(address) }
    KeepskyCard(modifier) {
        SectionTitle(tr("Say it in %@", Phrasebook.name(language)))
        Column {
            for (p in Phrase.entries) Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = tr("Shows the phrase full screen")) { showing = p }.heightIn(min = 56.dp).padding(vertical = Space.s),
                Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
            ) {
                Icon(p.icon, null, Modifier.size(22.dp), tint = c.sky)
                Column(Modifier.weight(1f)) {
                    Text(inLanguage(Phrasebook.phrase(language, p).orEmpty(), language), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, textDirection = TextDirection.Content), textAlign = TextAlign.Left, color = c.ink)
                    Text(p.own, style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
                Icon(Icons.Rounded.OpenInFull, null, Modifier.size(16.dp), tint = c.muted)
            }
        }
        Field(tr("Hotel or address for the taxi"), typed, { typed = it.take(200); onAddress(typed) })
        Text(tr("The address stays on this phone and is shown as you typed it. The phrases were translated by a computer."), style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
    showing?.let { p -> Dialog({ showing = null }, DialogProperties(usePlatformDefaultWidth = false)) { PhraseShow(language, p, typed) { showing = null } } }
}

@Composable
fun PhraseShow(language: String, p: Phrase, address: String, onClose: () -> Unit) {
    val c = Keepsky.colors
    Box(Modifier.fillMaxSize().background(c.sheet).systemBarsPadding()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.xl, vertical = 72.dp), Arrangement.spacedBy(Space.xl, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Text(inLanguage(Phrasebook.phrase(language, p).orEmpty(), language), style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold, lineHeight = 56.sp, textDirection = TextDirection.Content), color = c.ink, textAlign = TextAlign.Center)
            if (p == Phrase.Taxi && address.isNotBlank()) Text(address.trim(), style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold), color = c.route, textAlign = TextAlign.Center)
            Text("${p.own}\n${Phrasebook.name(language)}", style = MaterialTheme.typography.bodyLarge, color = c.muted, textAlign = TextAlign.Center)
        }
        IconTap(Icons.Rounded.Close, tr("Close"), onClose, Modifier.align(Alignment.TopEnd).padding(Space.s))
    }
}
