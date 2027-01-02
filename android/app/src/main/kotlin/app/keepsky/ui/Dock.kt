package app.keepsky.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.FlightTakeoff
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.keepsky.core.feed.ActivityUnread
import app.keepsky.core.feed.FeedModel
import app.keepsky.core.feed.FeedText
import app.keepsky.core.i18n.tr
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.keepsake.LocalFlightOpener
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.nav.Tab
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Motion
import app.keepsky.ui.theme.Space

// The dock: one floating pane of black glass with the tabs, and a raised button for a new post in its middle.

private const val LARGEST_LABEL = 1.3f
private val HEIGHT = 74.dp
/** How far the button for a new post stands above the pane. */
private val RISE = 10.dp
private val PANE = RoundedCornerShape(26.dp)
private val PLUS = RoundedCornerShape(17.dp)

/** One place in the dock. [tab] null opens something instead of being somewhere. */
private class Stop(val tab: Tab?, val title: String, val icon: ImageVector, val chosen: ImageVector, val go: () -> Unit)

@Composable
private fun stops(nav: Navigator, hasFeed: Boolean): List<Stop> {
    val device = LocalDevice.current
    fun to(tab: Tab) = { if (nav.tab != tab) device.tap(Device.Tap.Light); nav.select(tab) }
    return listOf(
        Stop(Tab.Feed, tr("Feed"), Icons.Outlined.PhotoLibrary, Icons.Rounded.PhotoLibrary, to(Tab.Feed)),
        Stop(Tab.Flights, tr("Flights"), Icons.Outlined.FlightTakeoff, Icons.Rounded.FlightTakeoff, to(Tab.Flights)),
        Stop(Tab.Passport, tr("Passport"), Icons.Outlined.Public, Icons.Rounded.Public, to(Tab.Passport)),
        Stop(null, tr("You##tab"), Icons.Outlined.AccountCircle, Icons.Outlined.AccountCircle) { onFeed(nav, hasFeed, Screen.Profile("me")) },
    )
}

/** On the feed, so a new post is there when it closes. Without a feed that is where the reason stands, and then its address. */
private fun compose(nav: Navigator, hasFeed: Boolean) {
    if (hasFeed) nav.select(Tab.Feed)
    onFeed(nav, hasFeed, Screen.NewPost())
}

private fun onFeed(nav: Navigator, hasFeed: Boolean, screen: Screen) = when {
    hasFeed -> nav.open(screen)
    nav.tab == Tab.Feed -> nav.open(Screen.Server)
    else -> nav.select(Tab.Feed)
}

@Composable
internal fun Dock(visible: Boolean, nav: Navigator, feed: FeedModel, canPost: Boolean, modifier: Modifier) {
    // A flight that opens through its window comes up over the dock at once.
    if (LocalFlightOpener.current?.shown == true) return
    val c = Keepsky.colors
    val reduce = LocalReduceMotion.current
    AnimatedVisibility(
        visible, modifier.fillMaxWidth(),
        enter = if (reduce) fadeIn(tween(150)) else slideInVertically(tween(250)) { it } + fadeIn(tween(150)),
        exit = if (reduce) fadeOut(tween(150)) else slideOutVertically(tween(200)) { it } + fadeOut(tween(150)),
    ) {
        // What scrolls under it fades into the ground before the screen ends.
        Box(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(0.15f to Color.Transparent, 0.75f to c.sheet)).navigationBarsPadding().padding(start = Space.l, end = Space.l, bottom = Space.s),
            contentAlignment = Alignment.BottomCenter,
        ) {
            BoxWithConstraints(Modifier.widthIn(max = 440.dp).fillMaxWidth().height(HEIGHT + RISE)) {
                // Longer names than there is room for are worse than slightly smaller ones.
                val largest = (maxWidth / 294.dp).coerceIn(1f, LARGEST_LABEL)
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(HEIGHT).shadow(18.dp, PANE).glass())
                val all = stops(nav, canPost)
                Row(Modifier.fillMaxWidth().fillMaxHeight().selectableGroup().padding(horizontal = 6.dp), verticalAlignment = Alignment.Bottom) {
                    all.take(2).forEach { Item(it, nav, feed, largest) }
                    Plus(largest) { compose(nav, canPost) }
                    all.drop(2).forEach { Item(it, nav, feed, largest) }
                }
            }
        }
    }
}

/** Compose can't blur what is behind a view, so the glass is nearly solid, as the iPhone's is with less transparency. */
@Composable
private fun Modifier.glass(): Modifier = if (Keepsky.colors.isDark) {
    clip(PANE).background(Brush.verticalGradient(listOf(Color(0xF22A2A30), Color(0xFA0E0E11))))
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.08f))), PANE)
} else clip(PANE).background(Color(0xF7FFFFFF)).border(1.dp, Keepsky.colors.line, PANE)

@Composable
private fun RowScope.Item(stop: Stop, nav: Navigator, feed: FeedModel, largest: Float = LARGEST_LABEL) {
    val c = Keepsky.colors
    val reduce = LocalReduceMotion.current
    val chosen = stop.tab != null && nav.tab == stop.tab
    val touch = remember { MutableInteractionSource() }
    val light by animateFloatAsState(if (chosen) 1f else 0f, Motion.snappy(reduce))
    val ink = if (chosen) c.ink else c.muted
    Column(
        Modifier.weight(1f).height(HEIGHT).clip(PLUS)
            .then(
                if (stop.tab != null) Modifier.selectable(chosen, touch, null, role = Role.Tab, onClick = stop.go)
                else Modifier.clickable(touch, null, role = Role.Button, onClick = stop.go),
            ).lift(touch).padding(bottom = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.Bottom), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(38.dp, 26.dp).drawBehind {
                if (light > 0f && c.isDark) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f * light), Color.Transparent), radius = 22.dp.toPx()), 22.dp.toPx())
            },
            Alignment.Center,
        ) { Unread(stop.tab, feed) { Icon(if (chosen) stop.chosen else stop.icon, null, Modifier.size(23.dp), tint = ink) } }
        Label(stop.title, ink, chosen, largest)
        // Where you are: a small light under the name.
        Box(Modifier.size(16.dp, 3.dp).graphicsLayer { scaleX = light; alpha = light }.background(c.ink, Corner.pill))
    }
}

/** Raised in the middle of the dock: a new post. */
@Composable
private fun RowScope.Plus(largest: Float, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    Column(
        Modifier.weight(1.1f).fillMaxHeight().clickable(touch, null, role = Role.Button, onClick = onClick).lift(touch).padding(bottom = 7.dp).clearAndSetSemantics { contentDescription = tr("Post a photo") },
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.Bottom), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlusTile()
        Label(tr("Post photo"), Keepsky.colors.muted, false, largest)
        Spacer(Modifier.height(3.dp))
    }
}

@Composable
private fun PlusTile() = Box(
    Modifier.size(52.dp).shadow(10.dp, PLUS).clip(PLUS).background(Brush.verticalGradient(listOf(Color(0xFF4B4B52), Color(0xFF1A1A1E), Color(0xFF111114))))
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.5f), Color.White.copy(alpha = 0.1f))), PLUS),
    Alignment.Center,
) { Icon(Icons.Rounded.Add, null, Modifier.size(28.dp), tint = Color.White) }

/** Rises a little under the thumb. */
@Composable
private fun Modifier.lift(touch: MutableInteractionSource): Modifier {
    val pressed by touch.collectIsPressedAsState()
    val up by animateFloatAsState(if (pressed && !LocalReduceMotion.current) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 385f))
    // For a keyboard or a remote, which has no thumb to show where it is.
    val focused by touch.collectIsFocusedAsState()
    val ring = if (focused) Modifier.border(2.dp, Keepsky.colors.route, PLUS) else Modifier
    return then(ring).graphicsLayer {
        translationY = -6.dp.toPx() * up
        scaleX = 1f + 0.08f * up
        scaleY = scaleX
        transformOrigin = TransformOrigin(0.5f, 1f)
    }
}

/** The dock has a fixed height, so its names stop growing before they would cover the icons. */
@Composable
private fun Label(text: String, ink: Color, strong: Boolean, largest: Float = LARGEST_LABEL) {
    val scale = LocalDensity.current.fontScale
    val base = MaterialTheme.typography.labelSmall.copy(fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium, letterSpacing = 0.sp)
    val style = if (scale > largest) base.copy(fontSize = base.fontSize * (largest / scale), lineHeight = base.lineHeight * (largest / scale)) else base
    Text(text, style = style, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Unread(tab: Tab?, feed: FeedModel, icon: @Composable () -> Unit) {
    val unread by feed.state.pick { it.unread }
    val shown = if (tab == Tab.Feed) unread else ActivityUnread()
    val text = FeedText.badge(shown) ?: return icon()
    val spoken = FeedText.spokenBadge(shown).orEmpty()
    BadgedBox(badge = { Badge(containerColor = Keepsky.colors.routeFill, contentColor = Color.White) { Text(text, Modifier.semantics { contentDescription = spoken }) } }) { icon() }
}

/** The same stops at the side, where the screen is wide. */
@Composable
internal fun Rail(nav: Navigator, feed: FeedModel, canPost: Boolean) {
    val c = Keepsky.colors
    val touch = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxHeight()) {
        Column(
            Modifier.fillMaxHeight().background(c.sheet)
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
                .width(88.dp).verticalScroll(rememberScrollState()).padding(vertical = Space.s).selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(Space.m, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val all = stops(nav, canPost)
            all.take(2).forEach { Row { Item(it, nav, feed) } }
            Column(
                Modifier.clickable(touch, null, role = Role.Button) { compose(nav, canPost) }.lift(touch).clearAndSetSemantics { contentDescription = tr("Post a photo") },
                verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PlusTile()
                Label(tr("Post photo"), c.muted, false)
            }
            all.drop(2).forEach { Row { Item(it, nav, feed) } }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
    }
}
