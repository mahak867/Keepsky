package app.keepsky.ui.keepsake

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Fmt
import app.keepsky.core.flight.Logbook
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.model.Coord
import app.keepsky.core.model.Flight
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.LocalClock
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.LocalDisplayFont
import app.keepsky.ui.theme.Space
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val WIDE = 360
private const val HIGH = 400
private val magenta = Color(0xFFFF4FB8)
private val edge = Color(0xFF0D1221)

/** The routes alone, as wide as they go, with the figures under them. Nothing behind, so it can lie on any photo. */
fun DrawScope.drawSticker(title: String, book: Logbook, miles: Boolean, letters: Letters) {
    val k = size.width / WIDE
    val p = Paper(this, letters, k)
    val routes = book.flights.groupBy { setOf(it.departure.airport.code, it.arrival.airport.code) }.values
    val most = routes.maxOf { it.size }.toFloat()
    // A route over the date line goes on past the edge of the map instead of back across all of it.
    val lines = routes.map { same -> same.size / most to unrolled(same.first()) }
    val all = lines.flatMap { it.second }
    val left = all.minOf { it.first }; val right = all.maxOf { it.first }
    val top = all.minOf { it.second }; val bottom = all.maxOf { it.second }
    val scale = min(304 / max(right - left, 12.0), 186 / max(bottom - top, 8.0))
    fun spot(at: Pair<Double, Double>) = p.at((180 + (at.first - (left + right) / 2) * scale).toFloat(), (122 + (at.second - (top + bottom) / 2) * scale).toFloat())
    val paths = lines.map { (share, line) -> share to Path().apply { line.forEachIndexed { i, c -> spot(c).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } } }
    val ends = lines.flatMap { listOf(it.second.first(), it.second.last()) }.map(::spot).distinct()
    fun stroke(width: Float) = Stroke(width * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // A dark edge under everything keeps it readable on a bright photo.
    for ((share, path) in paths) drawPath(path, edge.copy(alpha = 0.55f), style = stroke(4.6f + 2.2f * share))
    for (e in ends) drawCircle(edge.copy(alpha = 0.7f), 5.4f * k, e)
    for ((share, path) in paths) drawPath(path, magenta.copy(alpha = 0.6f + 0.4f * share), style = stroke(1.6f + 2.2f * share))
    for (e in ends) drawCircle(Color.White, 3.4f * k, e)

    fun words(text: String, x: Float, y: Float, letter: Float, color: Color = Color.White, room: Float = 320f, plain: Boolean = false, tracking: Float = 0f) {
        for ((dx, dy) in around) p.line(text, x + dx, y + dy, letter, edge, room = room, middle = true, plain = plain, tracking = tracking, alpha = 0.5f)
        p.line(text, x, y, letter, color, room = room, middle = true, plain = plain, tracking = tracking)
    }
    words(title, 180f, 252f, 15f, tracking = 3f)
    words(trCount(book.count, "%@ flight", "%@ flights"), 180f, 296f, 42f)
    val stats = listOf(Fmt.distance(book.distanceKm, miles) to tr("flown"), Fmt.duration(book.airborne) to tr("airborne"), book.countries.size.toString() to tr(if (book.countries.size == 1) "country" else "countries"))
    stats.forEachIndexed { i, (value, name) ->
        words(value, 68f + i * 112f, 332f, 17f, room = 106f)
        words(name, 68f + i * 112f, 349f, 11.5f, room = 106f, plain = true)
    }
    words(if (book.isSample) "Keepsky · ${tr("SAMPLE")}" else "Keepsky", 180f, 384f, 15f, magenta)
}

private val around = listOf(-0.8f to 0f, 0.8f to 0f, 0f to -0.8f, 0f to 0.9f, 0.6f to 0.7f, -0.6f to 0.7f)

private fun unrolled(f: Flight): List<Pair<Double, Double>> {
    var turn = 0.0
    var last: Coord? = null
    return GeoMath.greatCircle(f.departure.airport.coord, f.arrival.airport.coord, 64).map { c ->
        last?.let { if (abs(c.lon - it.lon) > 180) turn += if (c.lon < it.lon) 360.0 else -360.0 }
        last = c
        c.lon + turn to -c.lat
    }
}

fun stickerPicture(title: String, book: Logbook, miles: Boolean, letters: Letters): ImageBitmap = picture(WIDE * 3, HIGH * 3, 3f) { drawSticker(title, book, miles, letters) }

/** Your routes as a sticker with nothing behind them, for a photo or a story. */
@Composable
fun StickerScreen(year: Int?, flights: FlightsModel, nav: Navigator) {
    val state by flights.state.collectAsState()
    val clock = LocalClock.current
    val c = Keepsky.colors
    val miles = state.settings.useMiles
    val title = year?.toString() ?: tr("All time")
    val book = remember(state.flights, year) { Logbook.of(state.flights, clock(), year) }
    Column(Modifier.fillMaxSize().background(c.sheet).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(tr("Sticker"), { nav.back() }, Modifier.widthIn(max = Space.reading))
        if (book.count == 0) {
            if (state.loaded) EmptyState(Icons.Rounded.AutoAwesome, tr("No flights this year yet."), tr("Complete a flight and you can share a sticker of your routes."))
            return@Column
        }
        val resolver = LocalFontFamilyResolver.current
        val display = LocalDisplayFont.current
        val made by produceState<ImageBitmap?>(null, book, miles, title) {
            value = withContext(Dispatchers.Default) { runCatching { stickerPicture(title, book, miles, Letters(resolver, display)) }.getOrNull() }
        }
        Column(
            Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(horizontal = Space.edge).navigationBarsPadding().padding(bottom = Space.xl),
            Arrangement.spacedBy(Space.l), Alignment.CenterHorizontally,
        ) {
            // On a sky of our own here, so that its edges show. The picture itself has none.
            Box(
                Modifier.fillMaxWidth().aspectRatio(WIDE.toFloat() / HIGH).clip(Corner.card).background(Brush.verticalGradient(listOf(Color(0xFF244B86), Color(0xFF7FA3CC), Color(0xFFE9B78F)))).border(1.dp, c.line, Corner.card)
                    .semantics { contentDescription = "$title. ${trCount(book.count, "%@ flight", "%@ flights")}. ${Fmt.distance(book.distanceKm, miles)}"; role = Role.Image },
            ) { made?.let { Image(it, null, Modifier.fillMaxSize()) } }
            PictureButtons(tr("Share sticker"), "Keepsky-sticker-${year ?: "all-time"}") { stickerPicture(title, book, miles, it) }
            Text(tr("The picture has no background, so it can lie on a photo or a story."), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}
