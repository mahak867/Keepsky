package app.keepsky.ui.keepsake

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.geo.GlobeCamera
import app.keepsky.core.geo.GlobeView
import app.keepsky.core.geo.Land
import app.keepsky.core.i18n.tr
import app.keepsky.core.keepsake.PrintPoint
import app.keepsky.core.keepsake.StoryCard
import app.keepsky.core.keepsake.WindowLight
import app.keepsky.core.keepsake.YearRecap
import app.keepsky.core.model.Flight
import app.keepsky.ui.globe.GlobeMark
import app.keepsky.ui.globe.GlobeRoute
import app.keepsky.ui.globe.GlobeScene
import app.keepsky.ui.globe.drawEarth
import app.keepsky.ui.globe.planeShape
import app.keepsky.ui.theme.KeepskyColors
import java.time.Duration
import java.time.Instant
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

// The pages of a year and the year's card. One picture, one large figure as wide as the page, and quiet words.

/** The two looks a picture can be made in. They don't follow the app's, because the picture leaves it. */
class PictureLook(val dark: Boolean) {
    private val c = if (dark) KeepskyColors.Dark else KeepskyColors.Light
    val ground = if (dark) c.ground else c.sheet
    val ink = c.ink
    val soft = c.muted
    /** Names of things, and what counts. */
    val accent = c.route
    /** The way flown. */
    val way = c.mapLine
    val track = if (dark) Color.White.copy(alpha = 0.13f) else Color(0xFF0B1220).copy(alpha = 0.10f)
    val sample = c.warn
}

private const val SIDE = 28f

/** One page with what it needs to be drawn: the sky its flight flew through, and where to look at the Earth from. */
class StoryPage(val card: StoryCard, val year: Int, val sample: Boolean, flights: List<Flight>) {
    val light: WindowLight? = (card.visual as? StoryCard.Visual.Arc)?.flight?.let { WindowLight.of(it, it.arrival.best + Duration.ofHours(1)) }
    val earth: GlobeScene? = (card.visual as? StoryCard.Visual.Ring)?.takeIf { it.symbol == StoryCard.Symbol.Globe }?.let { routesOf(flights) }
    /** Coastlines as longitude and latitude, for the page of routes. */
    val coast: Path? = if (card.visual is StoryCard.Visual.Routes) coastline() else null
    val from: GlobeCamera = GlobeCamera.fitting(flights.flatMap { listOf(it.departure.airport.coord, it.arrival.airport.coord) }).copy(zoom = 1.0)
}

private fun routesOf(flights: List<Flight>, marks: Boolean = false): GlobeScene {
    val routes = flights.distinctBy { setOf(it.departure.airport.code, it.arrival.airport.code) }
    val ends = if (marks) flights.flatMap { listOf(it.departure.airport, it.arrival.airport) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.distinctBy { it.code } else emptyList()
    return GlobeScene(routes.map { GlobeRoute(it.departure.airport.coord, it.arrival.airport.coord, quiet = routes.size > 24) }, ends.map { GlobeMark(it.coord, it.code) })
}

private fun coastline() = Path().apply {
    for (ring in Land.world.rings) {
        var last = 0f
        for (i in 0 until ring.size) {
            val x = ring.xyz[i * 3]; val y = ring.xyz[i * 3 + 1]; val z = ring.xyz[i * 3 + 2]
            val lon = GeoMath.deg(atan2(y, x).toDouble()).toFloat()
            val lat = GeoMath.deg(asin(z.coerceIn(-1f, 1f)).toDouble()).toFloat()
            if (i == 0 || abs(lon - last) > 180) moveTo(lon, -lat) else lineTo(lon, -lat)
            last = lon
        }
    }
}

/** A moment with the sun up over [camera], a little to its left. */
private fun lit(camera: GlobeCamera): Instant = Instant.parse("2026-03-20T12:00:00Z") - Duration.ofSeconds((camera.center.lon * 240 + 5400).toLong())

/**
 * One page. [top] and [bottom] are kept clear, in units; [letter] makes the words larger for people who read larger
 * type, as far as they fit; [progress] draws the picture in and counts the figure up. [footer] signs the picture.
 */
fun DrawScope.drawStory(
    page: StoryPage, look: PictureLook, letters: Letters, pictures: WindowPictures, k: Float, top: Float = SIDE, bottom: Float = SIDE, letter: Float = 1f, progress: Float = 1f, footer: Boolean = false,
) {
    val p = Paper(this, letters, k)
    val card = page.card
    drawRect(look.ground)
    val foot = p.height - bottom - if (footer) 30f else 0f
    val tall = foot - top
    val wide = p.width > tall * 1.25f
    page.light?.let { light ->
        // The sky of that flight, sinking into the ground where the words begin.
        drawSkyBehind(light, pictures, horizon = if (wide) 0.6f else 0.42f)
        val clear = look.ground.copy(alpha = 0f)
        drawRect(Brush.verticalGradient(0f to look.ground.copy(alpha = 0.5f), 0.16f to clear, 0.36f to clear, 0.62f to look.ground.copy(alpha = 0.86f), 0.72f to look.ground, 1f to look.ground))
        if (wide) drawRect(Brush.horizontalGradient(0f to look.ground.copy(alpha = 0.9f), 0.5f to look.ground.copy(alpha = 0.5f), 0.7f to clear))
    }
    val onSky = page.light != null && look.dark
    p.line("KEEPSKY · ${page.year}", SIDE, top + 12, 12f, if (page.light != null) look.ink.copy(alpha = 0.85f) else look.soft, tracking = 2f)
    if (page.sample) p.line(tr("SAMPLE"), p.width - SIDE, top + 12, 12f, look.sample, end = true, tracking = 1.5f)
    if (footer) sign(p, look, p.height - bottom)

    val visual = card.visual
    if (visual is StoryCard.Visual.Recap) { drawRecap(p, look, card, visual.recap, top + 34, foot, wide, letter); return }

    val x = SIDE
    val room = if (wide) p.width / 2 - SIDE - 12 else p.width - 2 * SIDE
    var size = letter
    // Letters that reach below the line need more room under them.
    val hang = if (card.big.any { it in "gjpqyQ," }) 0.24f else 0.09f
    var figure: Float
    var detail: Float
    var eyebrow: Float
    while (true) {
        figure = p.filling(card.big, room, min(if (wide) 120f else 168f, tall * 0.3f))
        detail = p.block(card.detail, x, 0f, 15f * size, look.soft, room, draw = false)
        eyebrow = foot - detail - 14 - 23f * size * 1.15f - figure * hang - figure * 0.74f - 14
        if (size <= 0.8f || (if (wide) eyebrow > top + 40 else eyebrow - top > 210)) break
        size -= 0.1f
    }
    p.block(card.detail, x, foot - detail, 15f * size, look.soft, room)
    val title = foot - detail - 14
    p.line(card.title, x, title, 23f * size, look.ink, room = room)
    val counted = card.count?.let { if (progress < 1f) card.counted(it * progress) else null } ?: card.big
    p.line(counted, x - figure * 0.04f, title - 23f * size * 1.15f - figure * hang, figure, look.ink, room = room + 4, tracking = -figure * 0.02f)
    p.line(card.eyebrow.uppercase(), x, eyebrow, 12f * size, look.accent, room = room, tracking = 1.8f)

    val area = if (wide) Rect(p.width / 2 + 12, top + 24, p.width - SIDE, foot) else Rect(x, top + 34, p.width - SIDE, eyebrow - 12f * size - 20)
    if (area.height < 70) return
    when (visual) {
        is StoryCard.Visual.Ring -> drawRing(p, look, page, visual, area, progress)
        is StoryCard.Visual.Routes -> drawRoutes(p, look, visual.flights, page.coast, area, progress)
        is StoryCard.Visual.Arc -> drawArc(p, look, visual, area, progress, onSky)
        is StoryCard.Visual.Chips -> chips(p, look, visual.codes, area)
        is StoryCard.Visual.Contrails -> drawContrails(p, look, visual.paths, area, progress)
        is StoryCard.Visual.Ranking -> ranking(p, look, visual.rows, area, size)
        is StoryCard.Visual.Recap -> Unit
    }
}

private fun sign(p: Paper, look: PictureLook, y: Float) {
    p.scope.drawMark(Rect(p.at(SIDE, y - 17), Size(17 * MARK_ASPECT * p.k, 17 * p.k)))
    p.line(tr("Tracked with Keepsky"), SIDE + 20, y - 4, 12f, look.soft)
}

// The pictures on the pages

private fun DrawScope.drawRing(p: Paper, look: PictureLook, page: StoryPage, ring: StoryCard.Visual.Ring, area: Rect, progress: Float) {
    val r = min(min(area.width, area.height) / 2, 150f)
    val at = Offset(area.center.x * p.k, area.center.y * p.k)
    val line = r * 0.075f
    val inner = (r - line * 2.6f) * p.k
    val box = Rect(at, (r - line / 2) * p.k)
    if (page.earth != null) {
        val side = inner * 2
        drawEarth(GlobeView(page.from, side, side, at.x, at.y), page.earth, lit(page.from), look.way, p.letters.measurer, TextStyle())
    } else {
        // A clock face, with the hands apart by the share the ring shows, or a tick.
        drawCircle(look.track, inner, at, alpha = 0.5f)
        val pen = Stroke(line * 1.1f * p.k, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val mark = Path().apply {
            if (ring.symbol == StoryCard.Symbol.Late) { moveTo(at.x, at.y - inner * 0.58f); lineTo(at.x, at.y); lineTo(at.x + inner * 0.36f, at.y + inner * 0.2f) }
            else { moveTo(at.x - inner * 0.36f, at.y + inner * 0.02f); lineTo(at.x - inner * 0.08f, at.y + inner * 0.3f); lineTo(at.x + inner * 0.4f, at.y - inner * 0.28f) }
        }
        drawPath(mark.upTo(progress), look.ink, style = pen)
    }
    drawArc(look.track, 0f, 360f, false, box.topLeft, box.size, style = Stroke(line * p.k))
    val turn = 360f * ring.share.toFloat().coerceIn(0.004f, 1f) * progress
    drawArc(if (page.earth != null) look.way else if (ring.symbol == StoryCard.Symbol.Late) look.sample else look.accent, -90f, turn, false, box.topLeft, box.size, style = Stroke(line * p.k, cap = StrokeCap.Round))
}

/** Every route once, longitude and latitude straight to across and down; the more often flown, the thicker. */
private fun DrawScope.drawRoutes(p: Paper, look: PictureLook, flights: List<Flight>, coast: Path?, area: Rect, progress: Float) {
    val groups = flights.groupBy { setOf(it.departure.airport.code, it.arrival.airport.code) }.values
    val most = groups.maxOf { it.size }.toFloat()
    val ends = flights.flatMap { listOf(it.departure.airport, it.arrival.airport) }.distinctBy { it.code }
    // A route across the date line needs the whole world in the frame.
    val across = groups.any { abs(it[0].departure.airport.lon - it[0].arrival.airport.lon) > 180 }
    val west = if (across) -180.0 else ends.minOf { it.lon }
    val east = if (across) 180.0 else ends.maxOf { it.lon }
    val south = ends.minOf { it.lat }
    val north = ends.maxOf { it.lat }
    val scale = min(area.width / max(24.0, east - west + 12), area.height / max(12.0, north - south + 12))
    fun spot(lat: Double, lon: Double) = p.at((area.center.x + (lon - (west + east) / 2) * scale).toFloat(), (area.center.y - (lat - (north + south) / 2) * scale).toFloat())
    if (coast != null) clipRect(0f, (area.top - 10) * p.k, size.width, (area.bottom + 14) * p.k) {
        val shore = Path().apply {
            addPath(coast)
            transform(Matrix().apply { spot(0.0, 0.0).let { translate(it.x, it.y) }; scale((scale * p.k).toFloat(), (scale * p.k).toFloat()) })
        }
        drawPath(shore, look.ink, alpha = if (look.dark) 0.20f else 0.24f, style = Stroke(0.8f * p.k))
    }
    for (g in groups) {
        val share = g.size / most
        val points = GeoMath.greatCircle(g[0].departure.airport.coord, g[0].arrival.airport.coord, 64)
        val line = Path()
        points.forEachIndexed { i, c ->
            if (i > (points.size - 1) * progress) return@forEachIndexed
            val s = spot(c.lat, c.lon)
            if (i == 0 || abs(c.lon - points[i - 1].lon) > 180) line.moveTo(s.x, s.y) else line.lineTo(s.x, s.y)
        }
        if (look.dark) drawPath(line, look.way, alpha = 0.2f, style = Stroke(9 * p.k, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(line, look.way, alpha = 0.6f + 0.4f * share, style = Stroke((1.6f + 1.8f * share) * p.k, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    for (a in ends) spot(a.lat, a.lon).let { drawCircle(look.ground, 4.4f * p.k, it); drawCircle(look.ink, 2.8f * p.k, it) }
}

/** The way from one airport to the other, with the plane on it. */
private fun DrawScope.drawArc(p: Paper, look: PictureLook, arc: StoryCard.Visual.Arc, area: Rect, progress: Float, onSky: Boolean) {
    val y = min(area.bottom - 26, area.top + area.width * 0.62f)
    val a = Offset(area.left + 6, y)
    val b = Offset(area.right - 6, y)
    val c = Offset(area.center.x, max(area.top - (y - area.top) * 0.7f, y - area.width * 0.85f))
    fun spot(u: Float) = (a * ((1 - u) * (1 - u)) + c * (2 * u * (1 - u)) + b * (u * u)) * p.k
    val way = Path().apply { for (i in 0..60) spot(i / 60f).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
    val ink = if (onSky) Color.White else look.ink
    drawPath(way, ink.copy(alpha = 0.45f), style = Stroke(2 * p.k, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1 * p.k, 7 * p.k))))
    drawPath(way.upTo(progress), look.way, style = Stroke(3 * p.k, cap = StrokeCap.Round))
    for (e in listOf(a, b)) { drawCircle(look.way, 5 * p.k, e * p.k); drawCircle(Color.White, 2.4f * p.k, e * p.k) }
    p.line(arc.from, a.x - 5, y + 22, 14f, ink)
    p.line(arc.to, b.x + 5, y + 22, 14f, ink, end = true)
    val u = 0.5f * progress
    val here = spot(u)
    val step = spot(min(1f, u + 0.01f)) - spot(max(0f, u - 0.01f))
    translate(here.x, here.y) {
        rotate((atan2(step.y, step.x) * 180 / PI).toFloat() + 90f, Offset.Zero) {
            val shape = planeShape(1.35f * p.k)
            drawPath(shape, if (look.dark) Color(0xFF05060A) else Color.White, style = Stroke(5 * p.k, join = StrokeJoin.Round))
            drawPath(shape, if (look.dark) Color.White else look.ink)
        }
    }
}

/** Airport codes as tags, from the foot of [area] up. */
private fun chips(p: Paper, look: PictureLook, codes: List<String>, area: Rect) {
    if (codes.isEmpty()) return
    fun rowsAt(size: Float): List<List<Pair<String, Float>>> {
        val rows = ArrayList<MutableList<Pair<String, Float>>>()
        var left = 0f
        for (code in codes) {
            val w = p.wide(code, size) + size * 1.1f
            if (rows.isEmpty() || left + w > area.width) { rows += mutableListOf<Pair<String, Float>>(); left = 0f }
            rows.last() += code to w
            left += w + 8
        }
        return rows
    }
    // As large as the room lets them be.
    val size = (42 downTo 18 step 3).map { it.toFloat() }.firstOrNull { rowsAt(it).size * (it * 1.75f + 8) <= area.height } ?: 18f
    val high = size * 1.75f
    val rows = rowsAt(size)
    val shown = rows.take(max(1, ((area.height + 8) / (high + 8)).toInt()))
    shown.forEachIndexed { i, row ->
        var x = area.left
        val y = area.bottom - (shown.size - i) * (high + 8) + 8
        for ((code, w) in row) {
            p.scope.drawRoundRect(look.track, p.at(x, y), p.box(w, high), CornerRadius(12 * p.k))
            p.line(code, x + w / 2, y + high * 0.68f, size, look.ink, middle = true)
            x += w + 8
        }
    }
}

/** The last ones made, with what they were made for. A picture to share may be drawn on another thread meanwhile. */
@Volatile private var trails: Pair<List<Any>, List<Path>>? = null

private fun contrails(p: Paper, paths: List<List<PrintPoint>>, area: Rect): List<Path> {
    val side = min(area.width, area.height * 1.5f)
    // The paths rarely fill the square they were scaled into, so they are fitted to the room again.
    val all = paths.flatten()
    val w = all.maxOf { it.x } - all.minOf { it.x }
    val h = all.maxOf { it.y } - all.minOf { it.y }
    val s = min(side / max(w, 1e-6), area.height / max(h, 1e-6))
    return paths.map { path ->
        Path().apply {
            path.forEachIndexed { i, q ->
                val c = p.at((area.center.x + (q.x - 0.5) * s).toFloat(), (area.center.y + (q.y - 0.5) * s).toFloat())
                if (i == 0) moveTo(c.x, c.y) else lineTo(c.x, c.y)
            }
        }
    }
}

/** The year's paths on one projection, drawing themselves in. */
private fun DrawScope.drawContrails(p: Paper, look: PictureLook, paths: List<List<PrintPoint>>, area: Rect, progress: Float) {
    val key = listOf(System.identityHashCode(paths), area, p.at(0f, 0f), p.k)
    // They are the same on every frame of the drawing-in, so they are made once.
    val lines = trails?.takeIf { it.first == key }?.second ?: contrails(p, paths, area).also { trails = key to it }
    for (whole in lines) {
        val line = whole.upTo(progress)
        for (i in 1..4) drawPath(line, look.way, alpha = 0.085f, style = Stroke(i * 3.4f * p.k, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(line, look.ink, alpha = 0.92f, style = Stroke(1.7f * p.k, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** The most-flown routes, numbered. */
private fun ranking(p: Paper, look: PictureLook, rows: List<String>, area: Rect, letter: Float) {
    val high = min(80f * min(letter, 1.3f), area.height / rows.size)
    rows.forEachIndexed { i, row ->
        val foot = area.bottom - (rows.size - 1 - i) * high
        val (route, times) = row.split("  ·  ", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        val size = high * 0.42f
        p.line("${i + 1}", area.left, foot - high * 0.3f, size, if (i == 0) look.accent else look.soft)
        p.line(route, area.left + 30, foot - high * 0.3f, size, look.ink, room = area.width * 0.6f)
        p.line(times, area.right, foot - high * 0.3f, size * 0.58f, look.soft, room = area.width * 0.4f - 38, end = true, plain = true)
        if (i < rows.lastIndex) p.scope.drawRect(look.track, p.at(area.left, foot), p.box(area.width, 1f))
    }
}

// The year on one page

private fun drawRecap(p: Paper, look: PictureLook, card: StoryCard, recap: YearRecap, top: Float, foot: Float, wide: Boolean, letter: Float) {
    val gap = 28f
    val room = if (wide) (p.width - 2 * SIDE - gap) / 2 else p.width - 2 * SIDE

    /** Lays the page out at [s] of its size and gives where it ends. Draws only when asked. */
    fun flow(s: Float, draw: Boolean): Float {
        var x = SIDE
        var y = top
        fun line(words: String, down: Float, size: Float, color: Color, at: Float = x, room_: Float = room, track: Float = 0f, plain: Boolean = false) {
            y += down * s
            if (draw) p.line(words, at, y, size * s, color, room = room_, tracking = track, plain = plain)
        }
        line(card.eyebrow.uppercase(), 14f, 12f, look.accent, track = 1.8f)
        val figure = p.filling(card.big, room, 76f * s) / s
        line(card.big, figure * 0.78f + 8, figure, look.ink)
        line(card.title, figure * 0.24f + 19, 17f, look.soft)
        y += 10 * s
        val cell = room / 2
        for (pair in recap.totals.chunked(2)) {
            y += 27 * s
            pair.forEachIndexed { i, t ->
                if (draw) {
                    p.line(t.value, x + i * cell, y, 21f * s, look.ink, room = cell - 18)
                    p.line(t.label, x + i * cell, y + 15 * s, 11.5f * s, look.soft, room = cell - 10, plain = true)
                }
            }
            y += 17 * s
        }
        var end = y
        if (wide) { x = SIDE + room + gap; y = top - 12 * s } else y += 4 * s
        for (r in recap.records) {
            line(r.label.uppercase(), 24f, 10f, look.accent, track = 1.4f)
            line(r.value, 17f, 14.5f, look.ink)
        }
        if (recap.topRoutes.isNotEmpty()) {
            line(tr("Top routes").uppercase(), 24f, 10f, look.accent, track = 1.4f)
            recap.topRoutes.forEachIndexed { i, r -> line("${i + 1}   $r", 17f, 13.5f, look.ink) }
        }
        recap.newThisYear?.let { line(it, 25f, 12.5f, look.soft, plain = true) }
        end = max(end, y)
        return end
    }

    var s = 1.35f * letter.coerceIn(1f, 1.3f)
    while (s > 0.45f && flow(s, false) > foot) s -= 0.03f
    // What is left over goes above and below in part, so a tall phone doesn't end in an empty half.
    p.scope.translate(0f, ((foot - flow(s, false)) * 0.18f).coerceAtLeast(0f) * p.k) { flow(s, true) }
}

/** The page as a picture, 1080 by 1920. */
fun storyPicture(page: StoryPage, look: PictureLook, letters: Letters, pictures: WindowPictures): ImageBitmap =
    picture(1080, 1920, 3f) { drawStory(page, look, letters, pictures, 3f, top = 30f, bottom = 26f, footer = true) }

// The year's card

/** What the card of a year, or of all your flights, says. [period] has no days in it unless the person wants them. */
class YearCardFacts(val title: String, val flights: List<Flight>, val recap: YearRecap, val count: String, val period: String, val sample: Boolean) {
    val spoken: String get() = "$title. $period. ${recap.speech}"
}

/** The Earth with the year's flights on it, the year as wide as the card, and what they add up to. 360 by 640 units. */
fun DrawScope.drawYearCard(facts: YearCardFacts, look: PictureLook, letters: Letters) {
    val k = size.width / 360
    val p = Paper(this, letters, k)
    drawRect(look.ground)
    val scene = routesOf(facts.flights, marks = true)
    val seen = GlobeCamera.fitting(facts.flights.flatMap { listOf(it.departure.airport.coord, it.arrival.airport.coord) }, margin = 0.62)
    val camera = seen.copy(zoom = seen.zoom.coerceIn(1.0, 2.6) * 1.06)
    val area = Rect(0f, 0f, 360 * k, 372 * k)
    val view = GlobeView(camera, area.width, area.height, area.center.x, 186 * k)
    drawEarth(view, scene, lit(camera), look.way, letters.at(this.density), TextStyle(fontFamily = letters.display, fontWeight = FontWeight.Bold, fontSize = 11.sp))
    // It sinks into the words.
    val clear = look.ground.copy(alpha = 0f)
    drawRect(Brush.verticalGradient(0f to clear, 0.55f to look.ground.copy(alpha = 0.75f), 1f to look.ground, startY = 250 * k, endY = 392 * k), Offset(0f, 250 * k), Size(size.width, 142 * k))
    drawRect(look.ground, Offset(0f, 391 * k), Size(size.width, size.height - 391 * k))
    if (facts.sample) {
        val w = p.wide(tr("SAMPLE TRIPS"), 11f) + 20
        drawRoundRect(look.sample, p.at(SIDE, 24f), p.box(w, 22f), CornerRadius(11 * k))
        p.line(tr("SAMPLE TRIPS"), SIDE + 10, 39f, 11f, if (look.dark) Color(0xFF241400) else Color.White)
    }

    val room = 360 - 2 * SIDE
    val figure = p.filling(facts.title, room + 6, 150f)
    p.line(facts.title, SIDE - figure * 0.05f, 386f, figure, look.ink, tracking = -figure * 0.02f)
    p.line(facts.count, SIDE, 410f, 15f, look.ink, room = room)
    p.line(facts.period, 360 - SIDE, 410f, 12f, look.soft, room = room - p.wide(facts.count, 15f) - 12, end = true, plain = true)
    val col = room / 3
    facts.recap.totals.forEachIndexed { i, t ->
        val x = SIDE + i % 3 * col
        val y = 446f + i / 3 * 42
        p.line(t.value, x, y, 20f, look.ink, room = col - 10)
        p.line(t.label, x, y + 14, 10.5f, look.soft, room = col - 8, plain = true)
    }
    val rows = facts.recap.records.map { it.label to it.value } + listOfNotNull(
        facts.recap.topRoutes.firstOrNull()?.let { tr("Top route") to it }, facts.recap.newThisYear?.let { tr("New this year") to it },
    )
    rows.forEachIndexed { i, (name, value) ->
        val y = 531f + i * min(27f, 82f / rows.size)
        drawRect(look.track, p.at(SIDE, y - 13.5f), p.box(room, 0.8f))
        p.line(name, SIDE, y, 10.5f, look.soft, room = 100f, plain = true)
        p.line(value, 360 - SIDE, y, 11.5f, look.ink, room = room - 108, end = true)
    }
    sign(p, look, 624f)
}

fun yearCardPicture(facts: YearCardFacts, look: PictureLook, letters: Letters): ImageBitmap = picture(1080, 1920, 3f) { drawYearCard(facts, look, letters) }
