package app.keepsky.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsky.core.feed.FeedLimits
import app.keepsky.core.feed.FeedModel
import app.keepsky.core.feed.FeedProfile
import app.keepsky.core.feed.FeedRules
import app.keepsky.core.feed.PreparedPhoto
import app.keepsky.core.feed.ProfileEdit
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.ui.feed.Avatar
import app.keepsky.ui.feed.ConfirmDialog
import app.keepsky.ui.feed.FeedActions
import app.keepsky.ui.feed.FeedFrame
import app.keepsky.ui.feed.FeedJoin
import app.keepsky.ui.feed.FeedTrouble
import app.keepsky.ui.feed.TextBox
import app.keepsky.ui.feed.TextLink
import app.keepsky.ui.feed.nameProblem
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.GuardBack
import app.keepsky.ui.kit.IconTap
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.LocalPickedPhotos
import app.keepsky.ui.kit.PickedPhoto
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.Skeleton
import app.keepsky.ui.kit.SwitchRow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Your name, photo, a line about you, home airport and who sees the details. Saved together. */
@Composable
fun EditProfileScreen(feed: FeedModel, flights: FlightsModel, nav: Navigator, modifier: Modifier = Modifier) {
    val state by feed.state.collectAsState()
    val mine by remember(feed) { feed.profile("me") }.collectAsState()
    FeedFrame(feed, nav, modifier, bottom = 76.dp) { actions ->
        val profile = mine.profile
        val problem = mine.problem
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            when {
                profile != null -> EditForm(profile, feed, flights, nav, actions)
                else -> {
                    ScreenBar(tr("Edit profile"), { nav.back() }, Modifier.widthIn(max = Space.reading))
                    if (state.account == null && !mine.loading) FeedJoin(feed, null, onClose = null, onJoined = { feed.refreshProfile("me") })
                    else if (problem != null) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { FeedTrouble(problem, state.online, { feed.refreshProfile("me") }) }
                    else Column(Modifier.widthIn(max = Space.reading).padding(Space.edge), Arrangement.spacedBy(Space.xl), Alignment.CenterHorizontally) {
                        Skeleton(Modifier.size(104.dp), CircleShape)
                        repeat(3) { Skeleton(Modifier.fillMaxWidth().height(52.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditForm(start: FeedProfile, feed: FeedModel, flights: FlightsModel, nav: Navigator, actions: FeedActions) {
    val device = LocalDevice.current
    val scope = rememberCoroutineScope()
    // What it was when the screen opened: a refresh meanwhile doesn't type over you.
    val was = remember { start }
    var name by rememberSaveable { mutableStateOf(was.displayName) }
    var bio by rememberSaveable { mutableStateOf(was.bio) }
    var home by rememberSaveable { mutableStateOf(was.homeAirport.orEmpty()) }
    var private by rememberSaveable { mutableStateOf(was.isPrivate) }
    var photo by remember { mutableStateOf<PreparedPhoto?>(null) }
    var noPhoto by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf<String?>(null) }
    var leaving by remember { mutableStateOf(false) }

    val edit = ProfileEdit(
        displayName = FeedRules.tidy(name).takeIf { it != was.displayName }, bio = FeedRules.tidy(bio).takeIf { it != was.bio },
        homeAirport = home.takeIf { it != was.homeAirport.orEmpty() }, avatar = photo, removeAvatar = noPhoto && was.avatar != null, isPrivate = private.takeIf { it != was.isPrivate },
    )
    val changed = photo != null || edit != ProfileEdit()
    val valid = FeedRules.cleanName(name) != null && FeedRules.cleanBio(bio) != null
    fun save() {
        busy = true
        refused = null
        scope.launch {
            val problem = feed.saveProfile(edit)
            busy = false
            if (problem == null) {
                device.tap(Device.Tap.Success)
                nav.back()
            } else refused = problem.message
        }
    }

    fun pick() = device.pickPhoto(square = true) {
        when (it) {
            is PickedPhoto.Ready -> { photo = it.photo; noPhoto = false }
            PickedPhoto.Unreadable -> actions.say(tr("That photo couldn't be opened. Try another one."))
            PickedPhoto.Cancelled -> Unit
        }
    }

    GuardBack(changed && !busy) { leaving = true }
    Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(tr("Edit profile"), { if (changed) leaving = true else nav.back() }, Modifier.widthIn(max = Space.reading))
        Column(
            Modifier.weight(1f).widthIn(max = Space.reading).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Space.edge),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Face(was, name, photo, noPhoto, onPick = ::pick, onRemove = { photo = null; noPhoto = true })
            TextBox(
                name, { name = it; refused = null }, tr("Display name"), showLabel = true, problem = nameProblem(name), limit = FeedLimits.MAX_NAME,
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
            TextBox(
                bio, { bio = it; refused = null }, tr("Bio"), hint = tr("A line about how you fly"), showLabel = true, limit = FeedLimits.MAX_BIO, lines = 2..4,
                problem = if (FeedRules.cleanBio(bio) == null) tr("A bio can be up to 160 characters on 4 lines.") else null,
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            HomeAirport(home, flights) { home = it }
            RowGroup {
                SwitchRow(tr("Private profile"), private, { private = it }, detail = tr("Only people you follow see your followers, who you follow, your routes and your travel counts. Your posts stay in the public feed."))
            }
            Spacer(Modifier.height(Space.s))
        }
        Column(
            Modifier.fillMaxWidth().background(Keepsky.colors.sheet).padding(horizontal = Space.edge, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            refused?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.bad, textAlign = TextAlign.Center) }
            PrimaryButton(tr("Save"), ::save, Modifier.widthIn(max = Space.reading).fillMaxWidth(), enabled = changed && valid, busy = busy)
        }
    }
    if (leaving) ConfirmDialog(tr("Discard your changes?"), tr("Your profile stays as it was."), tr("Discard"), { leaving = false }, dismiss = tr("Keep editing")) {
        leaving = false
        nav.back()
    }
}

/** Nearly round, so the camera in its corner isn't cut off. */
private val FACE = RoundedCornerShape(topStart = 54.dp, topEnd = 54.dp, bottomStart = 54.dp, bottomEnd = 20.dp)

@Composable
private fun Face(was: FeedProfile, name: String, photo: PreparedPhoto?, noPhoto: Boolean, onPick: () -> Unit, onRemove: () -> Unit) {
    val c = Keepsky.colors
    val has = photo != null || (was.avatar != null && !noPhoto)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Box(Modifier.size(108.dp).clip(FACE).clickable(role = Role.Button, onClick = onPick).semantics { contentDescription = if (has) tr("Choose another photo") else tr("Choose a photo") }) {
            Avatar(was.id, name, was.avatar.takeIf { photo == null && !noPhoto }, 104.dp, Modifier.align(Alignment.Center))
            if (photo != null) LocalPickedPhotos.current.Photo(photo, null, ContentScale.Crop, Modifier.align(Alignment.Center).size(104.dp).clip(CircleShape))
            Box(Modifier.align(Alignment.BottomEnd).size(38.dp).background(c.ground, CircleShape), contentAlignment = Alignment.Center) {
                Box(Modifier.size(32.dp).background(c.raised, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(18.dp), tint = c.ink) }
            }
        }
        if (has) TextLink(tr("Remove photo"), onRemove)
        Text(tr("Shown round, cropped to the middle. It's public, like your posts."), style = MaterialTheme.typography.bodySmall, color = c.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun HomeAirport(code: String, flights: FlightsModel, onPick: (String) -> Unit) {
    val c = Keepsky.colors
    var query by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf(emptyList<Airport>()) }
    LaunchedEffect(query) {
        if (query.isNotBlank()) delay(120)
        found = if (query.isBlank()) emptyList() else flights.searchAirports(query, 5).filter { it.iata.length == 3 }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr("Home airport"), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        if (code.isNotEmpty()) {
            val airport = remember(code) { flights.airport(code) }
            Row(
                Modifier.fillMaxWidth().clip(Corner.inner).background(if (c.isDark) c.raised else c.card).border(1.dp, c.line, Corner.inner).heightIn(min = 52.dp).padding(start = Space.l, end = Space.xs), horizontalArrangement = Arrangement.spacedBy(Space.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Home, null, Modifier.size(20.dp), tint = c.sky)
                Text(code, style = Keepsky.type.small, color = c.ink)
                Text(airport?.place.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconTap(Icons.Rounded.Close, tr("Remove home airport"), { onPick("") }, tint = c.muted)
            }
        } else {
            TextBox(query, { query = it }, tr("Home airport"), hint = tr("Search by code, city or name"))
            if (found.isNotEmpty()) RowGroup {
                found.forEach { a ->
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(a.iata); query = "" }.heightIn(min = 56.dp).padding(horizontal = Space.l, vertical = Space.s),
                        horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(a.iata, Modifier.widthIn(min = 44.dp), style = Keepsky.type.small, color = c.sky)
                        Column(Modifier.weight(1f)) {
                            Text(a.place, style = MaterialTheme.typography.bodyLarge, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(a.name, a.country).filter { it.isNotEmpty() }.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        Text(tr("Shown on your profile, and helps people near you find you."), style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}
