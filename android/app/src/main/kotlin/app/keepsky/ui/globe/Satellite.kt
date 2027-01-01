package app.keepsky.ui.globe

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.VertexMode
import androidx.compose.ui.graphics.Vertices
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.geo.GlobeMesh
import app.keepsky.core.geo.GlobeView
import app.keepsky.core.geo.SunMath
import kotlin.math.PI
import java.time.Instant

/**
 * NASA's pictures of the Earth by day and of its lights at night, all as plain latitude and longitude. [near] is the
 * large one, [far] the same at half the size: a whole globe drawn from the large one would glitter as it turns.
 */
class EarthPictures(near: ImageBitmap, far: ImageBitmap, lamps: ImageBitmap) {
    private val nearSize = near.width to near.height
    private val farSize = far.width to far.height
    private val lampSize = lamps.width to lamps.height
    private val nearPaint = paint(near)
    private val farPaint = paint(far)
    private val lampPaint = paint(lamps).apply { blendMode = BlendMode.Plus }

    private fun paint(of: ImageBitmap) = Paint().apply {
        shader = ImageShader(of, TileMode.Repeated, TileMode.Clamp)
        filterQuality = FilterQuality.Low
    }

    internal fun day(view: GlobeView): Pair<Paint, Pair<Int, Int>> =
        if (view.radius * 2 * PI > farSize.first * 1.1) nearPaint to nearSize else farPaint to farSize

    internal val night: Pair<Paint, Pair<Int, Int>> get() = lampPaint to lampSize
}

/** Null where the Earth is drawn from its coastlines: by choice, on a phone too weak for more, or while the pictures load. */
val LocalEarth = staticCompositionLocalOf<EarthPictures?> { null }

/** Where the pictures come from, on a phone that can show them. */
@Stable
interface EarthSource {
    /** The phone draws them well: they are large, and older versions of Android draw such a net by hand. */
    val supported: Boolean
    /** Null until [load] is through. */
    val pictures: EarthPictures?
    suspend fun load()
    /** Lets go of the pictures, which take a lot of room, until they are wanted again. */
    fun release() {}
}

val LocalEarthSource = staticCompositionLocalOf<EarthSource?> { null }

/** Gives every globe inside it the satellite pictures while [on]. */
@Composable
fun WithEarth(on: Boolean, content: @Composable () -> Unit) {
    val all = LocalEarthSource.current
    val source = all?.takeIf { on && it.supported }
    // Again when the phone took them back while the app was away.
    LaunchedEffect(source, source?.pictures == null) { source?.load() }
    LaunchedEffect(on) { if (!on) all?.release() }
    CompositionLocalProvider(LocalEarth provides source?.pictures, content = content)
}

private val corners: List<Int> = GlobeMesh.triangles.toList()

/**
 * The Earth as satellites see it. A net of triangles covers just the part of the globe in view and carries the picture;
 * each of its points is as bright as the sun makes it there, and where it is night the lamps are laid on top.
 */
internal fun DrawScope.drawSatellite(view: GlobeView, earth: EarthPictures, now: Instant) {
    val mesh = GlobeMesh.of(view, SunMath.subsolarPoint(now))
    val at = List(mesh.size) { Offset(mesh.x[it], mesh.y[it]) }
    fun picture(size: Pair<Int, Int>) = List(mesh.size) { Offset(mesh.u[it] * size.first, mesh.v[it] * size.second) }
    drawIntoCanvas { canvas ->
        val (day, daySize) = earth.day(view)
        canvas.drawVertices(
            Vertices(VertexMode.Triangles, at, picture(daySize), List(mesh.size) { i ->
                val d = mesh.day[i]; val e = mesh.edge[i]
                // By night a blue rest of the light stays, as the map on the iPhone has it.
                Color((0.10f + 0.98f * d).coerceAtMost(1f) * e, (0.13f + 0.95f * d).coerceAtMost(1f) * e, (0.22f + 0.86f * d).coerceAtMost(1f) * e)
            }, corners),
            BlendMode.Modulate, day,
        )
        if (mesh.day.any { it < 0.9f }) {
            val (lamps, size) = earth.night
            canvas.drawVertices(
                Vertices(VertexMode.Triangles, at, picture(size), List(mesh.size) { i ->
                    val n = (1f - mesh.day[i]).let { it * it } * mesh.edge[i]
                    Color(n, 0.84f * n, 0.58f * n)
                }, corners),
                BlendMode.Modulate, lamps,
            )
        }
    }
}
