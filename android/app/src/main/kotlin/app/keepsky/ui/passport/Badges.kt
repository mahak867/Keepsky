package app.keepsky.ui.passport

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.ConnectingAirports
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.passport.Achievements
import app.keepsky.core.passport.Badge
import app.keepsky.core.passport.BadgeBoard
import app.keepsky.core.passport.BadgeFamily
import app.keepsky.core.passport.BadgeSection
import app.keepsky.core.passport.EarnedLevel
import app.keepsky.ui.kit.Bar
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.GuardBack
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.SampleBadge
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.Skeleton
import app.keepsky.ui.kit.fitWords
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.settings.SettingsPage
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.KeepskyColors
import app.keepsky.ui.theme.LocalReduceMotion
import app.keepsky.ui.theme.Motion
import app.keepsky.ui.theme.Space
import app.keepsky.ui.theme.gloss
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.sin

/** What has been earned so far. Null while it is being worked out, which takes a moment for a long logbook. */
@Composable
private fun rememberBoard(flights: List<Flight>): State<BadgeBoard?> {
    val now by rememberNow(600_000)
    return produceState<BadgeBoard?>(null, flights, now) { value = withContext(Dispatchers.Default) { Achievements.evaluate(flights, now) } }
}

private fun BadgeFamily.icon(level: Int): ImageVector = when (this) {
    BadgeFamily.Airports -> Icons.Rounded.ConnectingAirports
    BadgeFamily.Countries -> Icons.Rounded.Flag
    BadgeFamily.Continents -> Icons.Rounded.Public
    BadgeFamily.Airlines -> Icons.Rounded.ConfirmationNumber
    // From the fourth level on the distance is the Moon's.
    BadgeFamily.Distance -> if (level >= 4) Icons.Rounded.NightsStay else Icons.Rounded.Language
    BadgeFamily.Flights -> Icons.Rounded.Flight
    BadgeFamily.Longest -> Icons.Rounded.Straighten
    BadgeFamily.RedEye -> Icons.Rounded.Bedtime
    BadgeFamily.Dawn -> Icons.Rounded.WbTwilight
    BadgeFamily.DateLine -> Icons.Rounded.CalendarToday
    BadgeFamily.Equator -> Icons.Rounded.WbSunny
    BadgeFamily.Polar -> Icons.Rounded.AcUnit
    BadgeFamily.RoundTrip -> Icons.Rounded.SyncAlt
    BadgeFamily.OnTime -> Icons.Rounded.Schedule
    BadgeFamily.Early -> Icons.Rounded.FastForward
    BadgeFamily.LongDelay -> Icons.Rounded.HourglassBottom
    BadgeFamily.Layover -> Icons.Rounded.LocalCafe
}

private fun BadgeFamily.tint(c: KeepskyColors): Color = when (this) {
    BadgeFamily.Airports, BadgeFamily.OnTime, BadgeFamily.Early -> c.ok
    BadgeFamily.Dawn, BadgeFamily.Equator, BadgeFamily.LongDelay, BadgeFamily.Layover -> c.warn
    else -> c.sky
}

/**
 * A badge like an instrument's dial: black glass with ticks along its edge, lit from the corner in the badge's colour.
 * The ring outside fills towards the next level. One not earned yet is only an outline.
 */
@Composable
internal fun Medallion(family: BadgeFamily, level: Int, size: Dp, modifier: Modifier = Modifier, progress: Float? = null) {
    val c = Keepsky.colors
    val dark = family.tint(KeepskyColors.Dark)
    val ring = if (level > 0) family.tint(c) else c.muted
    Box(modifier.size(size).clearAndSetSemantics { }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val whole = this.size.minDimension
            val line = maxOf(3.dp.toPx(), whole * 0.05f)
            if (progress != null) {
                val inset = Offset(line / 2, line / 2)
                val box = Size(whole - line, whole - line)
                drawArc(c.line, 0f, 360f, false, inset, box, style = Stroke(line))
                if (progress > 0f) drawArc(ring, -90f, 360f * progress.coerceIn(0.01f, 1f), false, inset, box, style = Stroke(line, cap = StrokeCap.Round))
            }
            val radius = whole / 2 - if (progress != null) line * 1.8f else 0f
            if (level == 0) {
                drawCircle(c.muted.copy(alpha = 0.6f), radius - 1.dp.toPx(), style = Stroke(maxOf(1.dp.toPx(), whole * 0.02f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(whole * 0.05f, whole * 0.045f))))
                return@Canvas
            }
            drawCircle(Brush.verticalGradient(listOf(Color(0xFF2A2D36), Color(0xFF0A0A0C)), center.y - radius, center.y + radius), radius)
            drawCircle(Brush.radialGradient(listOf(dark.copy(alpha = 0.55f), Color.Transparent), Offset(center.x + radius * 0.7f, center.y - radius * 0.7f), radius * 1.5f), radius)
            for (i in 0 until 36) {
                val a = i * Math.PI / 18
                val way = Offset(cos(a).toFloat(), sin(a).toFloat())
                drawLine(dark.copy(alpha = 0.7f), center + way * (radius * if (i % 3 == 0) 0.80f else 0.86f), center + way * (radius * 0.92f), maxOf(1f, whole * 0.012f))
            }
            drawCircle(Color.White.copy(alpha = 0.18f), radius - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
        }
        Icon(family.icon(level), null, Modifier.size(size * 0.36f), tint = if (level > 0) Color.White else c.muted)
    }
}

@Composable
private fun Pips(badge: Badge) {
    val c = Keepsky.colors
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(badge.family.levels.size) { i -> Box(Modifier.size(10.dp, 4.dp).clip(Corner.pill).background(if (i < badge.level) badge.family.tint(c) else c.line)) }
    }
}

/** The way in from the passport: the newest badges, and how many levels there are. */
@Composable
fun BadgesEntry(flights: List<Flight>, nav: Navigator, modifier: Modifier = Modifier) {
    val board by rememberBoard(flights)
    val c = Keepsky.colors
    KeepskyCard(modifier, onClick = { nav.open(Screen.Badges()) }) {
        val b = board
        val said = if (b == null) tr("Badges") else "${tr("Badges")}, ${tr("%@ of %@ earned", b.earned.size, b.total)}"
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clearAndSetSemantics { contentDescription = said }, Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
                val latest = b?.latest(3).orEmpty()
                if (latest.isEmpty()) Medallion(BadgeFamily.Flights, 0, 44.dp)
                for (e in latest) Medallion(e.family, e.level, 44.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(tr("Badges"), style = MaterialTheme.typography.titleMedium, color = c.ink)
                Text(if (b == null) "" else tr("%@ of %@ earned", b.earned.size, b.total), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            }
        }
    }
}

/** Every badge, or with a [family] that one and its levels. */
@Composable
fun BadgesScreen(family: String?, flights: FlightsModel, nav: Navigator) {
    val state by flights.state.collectAsState()
    val board by rememberBoard(state.flights)
    val miles = state.settings.useMiles
    val one = family?.let(BadgeFamily::of)
    SettingsPage(if (one == null) tr("Badges") else one.title, nav) {
        val b = board
        if (b == null) { repeat(3) { Skeleton(Modifier.fillMaxWidth().height(148.dp), Corner.card) }; return@SettingsPage }
        if (one != null) { Levels(b[one], b.isSample, state.flights, miles); return@SettingsPage }
        Earned(b)
        for (section in BadgeSection.entries) Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            SectionTitle(section.title, Modifier.padding(start = Space.xs))
            Grid(section.families.map { b[it] }, miles) { nav.open(Screen.Badges(it.id)) }
        }
        Text(
            tr("Badges come only from your own flights once they land. Past flights you import earn them too."),
            Modifier.padding(horizontal = Space.xs), style = MaterialTheme.typography.bodySmall, color = Keepsky.colors.muted,
        )
    }
}

@Composable
private fun Earned(b: BadgeBoard) {
    val c = Keepsky.colors
    val big = LocalDensity.current.fontScale >= 1.4f
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.xs).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
            Text(b.earned.size.toString(), style = Keepsky.type.hero, color = c.ink)
            if (!big) Text(tr("of %@ levels earned", b.total), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = c.muted)
            if (b.isSample) SampleBadge()
        }
        if (big) Text(tr("of %@ levels earned", b.total), style = MaterialTheme.typography.titleMedium, color = c.muted)
        Bar(b.earned.size / b.total.toFloat())
    }
}

@Composable
private fun Grid(badges: List<Badge>, miles: Boolean, onOpen: (BadgeFamily) -> Unit) = BoxWithConstraints {
    val least = 104.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.55f)
    val across = ((maxWidth + Space.s) / (least + Space.s)).toInt().coerceIn(1, 5)
    val room = (maxWidth + Space.s) / across - Space.s - CELL_SIDE * 2
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        for (line in badges.chunked(across)) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(Space.s)) {
            for (b in line) Cell(b, miles, room, Modifier.weight(1f).fillMaxHeight()) { onOpen(b.family) }
            repeat(across - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private val CELL_SIDE = 6.dp

@Composable
private fun Cell(b: Badge, miles: Boolean, room: Dp, modifier: Modifier, onOpen: () -> Unit) {
    val c = Keepsky.colors
    Column(
        modifier.gloss(Corner.card).clickable(role = Role.Button, onClickLabel = tr("Shows how to earn it"), onClick = onOpen)
            .clearAndSetSemantics { contentDescription = "${b.family.title}, ${b.spoken(miles)}" }.padding(horizontal = CELL_SIDE, vertical = Space.m),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        Medallion(b.family, b.level, 76.dp, progress = b.progress.toFloat())
        Text(b.family.title, style = fitWords(b.family.title, MaterialTheme.typography.labelLarge, room), color = c.ink, textAlign = TextAlign.Center)
        Pips(b)
        Text(b.status(miles), style = MaterialTheme.typography.bodySmall, color = c.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Levels(b: Badge, isSample: Boolean, flights: List<Flight>, miles: Boolean) {
    val c = Keepsky.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Medallion(b.family, b.level, 150.dp, progress = b.progress.toFloat())
        if (isSample) SampleBadge()
        Text(b.status(miles), style = Keepsky.type.figure, color = if (b.isUnlocked) b.family.tint(c) else c.muted, textAlign = TextAlign.Center)
        Text(b.family.howToEarn, Modifier.widthIn(max = 420.dp), style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center)
    }
    KeepskyCard {
        SectionTitle(tr("Levels"))
        for (level in 1..b.family.levels.size) {
            val earned = b.earned.firstOrNull { it.level == level }
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
                Icon(if (earned != null) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(24.dp), tint = if (earned != null) b.family.tint(c) else c.muted)
                Column(Modifier.weight(1f)) {
                    Text(b.family.caption(level, miles), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                    Text(earned?.let { earnedLine(it, flights) } ?: tr("Not earned yet"), style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
            }
        }
    }
}

private fun earnedLine(e: EarnedLevel, flights: List<Flight>): String {
    val f = flights.firstOrNull { it.id == e.flightId }
    val day = Fmt.dayYear(e.at, f?.arrival?.airport?.zone ?: ZoneId.systemDefault())
    return if (f == null) tr("Earned %@", day) else tr("Earned %@ on %@", day, "${f.departure.airport.code} → ${f.arrival.airport.code}")
}

/** Says once, over whatever is open, that a landing has earned a badge. An old or imported logbook earns quietly. */
@Composable
fun BadgeMoment(flights: FlightsModel, onShow: (Boolean) -> Unit) {
    val state by flights.state.collectAsState()
    val board by rememberBoard(state.flights)
    val now by rememberNow(600_000)
    var waiting by remember { mutableStateOf(emptyList<EarnedLevel>()) }
    LaunchedEffect(board, state.loaded) {
        val b = board?.takeIf { state.loaded } ?: return@LaunchedEffect
        val s = state.settings
        val (show, seen) = Achievements.celebrations(b, s.badgesSince?.let(Instant::ofEpochMilli), s.badgesSeen)
        if (s.badgesSince == null || seen != s.badgesSeen) flights.updateSettings { it.copy(badgesSince = it.badgesSince ?: now.toEpochMilli(), badgesSeen = it.badgesSeen + seen) }
        waiting = (waiting + show).distinctBy { it.id }
    }
    LaunchedEffect(waiting.isEmpty()) { onShow(waiting.isNotEmpty()) }
    val e = waiting.firstOrNull() ?: return
    BadgeCard(e, state.flights.firstOrNull { it.id == e.flightId }, state.settings.useMiles) { waiting = waiting.drop(1) }
}

@Composable
internal fun BadgeCard(e: EarnedLevel, f: Flight?, miles: Boolean, onDone: () -> Unit) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val reduce = LocalReduceMotion.current
    val shown = remember(e.id) { Animatable(0f) }
    GuardBack(true, onDone)
    LaunchedEffect(e.id) { device.tap(Device.Tap.Success); shown.animateTo(1f, Motion.bouncy(reduce)) }
    val fade = shown.value.coerceIn(0f, 1f)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f * fade)).clickable(remember { MutableInteractionSource() }, null, onClickLabel = tr("Close"), onClick = onDone).padding(Space.xl),
        Alignment.Center,
    ) {
        Column(
            // Taps on the card itself don't close it.
            Modifier.widthIn(max = 340.dp).alpha(fade).clip(Corner.sheet.copy(bottomStart = Corner.sheet.topStart, bottomEnd = Corner.sheet.topEnd)).background(c.card)
                .border(1.dp, c.line, Corner.sheet.copy(bottomStart = Corner.sheet.topStart, bottomEnd = Corner.sheet.topEnd))
                .clickable(remember { MutableInteractionSource() }, null, onClick = {}).verticalScroll(rememberScrollState()).padding(Space.xl),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Text(tr("Badge earned"), Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, style = MaterialTheme.typography.labelLarge, color = e.family.tint(c))
            Medallion(e.family, e.level, 132.dp, Modifier.scale(if (reduce) 1f else 0.5f + 0.5f * shown.value), progress = fade)
            Text(e.family.title, Modifier.semantics { heading() }, style = Keepsky.type.title, color = c.ink, textAlign = TextAlign.Center)
            Text(e.family.caption(e.level, miles), style = MaterialTheme.typography.titleMedium, color = c.ink, textAlign = TextAlign.Center)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (e.family.levels.size > 1) Text(tr("Level %@ of %@", e.level, e.family.levels.size), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                if (f != null) Text("${f.number} · ${f.departure.airport.code} → ${f.arrival.airport.code}", style = MaterialTheme.typography.bodyMedium, color = c.muted)
            }
            PrimaryButton(tr("Nice!"), onDone, Modifier.fillMaxWidth())
        }
    }
}
