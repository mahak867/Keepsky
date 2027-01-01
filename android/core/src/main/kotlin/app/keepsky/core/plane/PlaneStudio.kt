package app.keepsky.core.plane

import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** A picture to paint a plane with, as plain 0xRRGGBB numbers. */
class Paint(val width: Int, val height: Int, val pixels: IntArray)

/**
 * Draws a [PlaneShape] the way a photographer would show it: soft lamps overhead, a floor that mirrors it a little and a
 * soft shadow. It works the pixels out itself, so it looks the same on every phone and needs no graphics library.
 *
 * Not for two threads at once: it keeps its work sheets from one picture to the next.
 *
 * @param tail the airline's colour for the tail and the engines, 0xRRGGBB
 */
class PlaneStudio(private val shape: PlaneShape, pictures: List<Paint?>, tail: Int, private val dark: Boolean) {
    private val n = shape.points.size / 3
    private val size: Float
    private val lowest: Float
    private val ground: Float

    private val x = FloatArray(n); private val y = FloatArray(n); private val z = FloatArray(n)
    private val nx = FloatArray(n); private val ny = FloatArray(n); private val nz = FloatArray(n)
    private val sx = FloatArray(n); private val sy = FloatArray(n); private val sw = FloatArray(n)

    private var depth = FloatArray(0)
    private var seen = IntArray(0)
    private var mirrorDepth = FloatArray(0)
    private var mirrorSeen = IntArray(0)

    // The sun's own view: how near the plane comes to it in each square, and how much of the floor lies in its shade.
    private val near = FloatArray(SHADE * SHADE)
    private val shade = FloatArray(SHADE * SHADE)
    private val spare = FloatArray(SHADE * SHADE)

    private val paints = pictures.map { it?.let(::levels) }
    private val red = FloatArray(shape.stuff.size); private val green = FloatArray(shape.stuff.size); private val blue = FloatArray(shape.stuff.size)

    private val floorInk = if (dark) 0x0B0C0F else 0xDCE4EE
    private val pool = if (dark) 0x23272F else 0xF3F6FA

    init {
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE; var low = Float.MAX_VALUE
        for (i in 0 until n) {
            lo = min(lo, shape.points[i * 3]); hi = max(hi, shape.points[i * 3]); low = min(low, shape.points[i * 3 + 1])
        }
        // Every type fills the stage alike: nose to tail is ten.
        size = 10f / (hi - lo)
        lowest = low * size
        ground = lowest - 0.55f
        for ((i, s) in shape.stuff.withIndex()) {
            red[i] = if (s.livery) linear[tail shr 16 and 255] else s.red
            green[i] = if (s.livery) linear[tail shr 8 and 255] else s.green
            blue[i] = if (s.livery) linear[tail and 255] else s.blue
        }
    }

    /**
     * The plane turned [turn] degrees and looked down on from [tip] degrees, into [out] as opaque ARGB, [width] times
     * [height] long. Gives up, with false, as soon as [wanted] says no.
     */
    fun draw(width: Int, height: Int, turn: Float, tip: Float, out: IntArray, wanted: () -> Boolean = { true }): Boolean {
        require(out.size >= width * height)
        val a = turn * RAD
        val c = cos(a); val s = sin(a)
        for (i in 0 until n) {
            val px = shape.points[i * 3] * size; val pz = shape.points[i * 3 + 2] * size
            x[i] = px * c + pz * s; y[i] = shape.points[i * 3 + 1] * size; z[i] = -px * s + pz * c
            val mx = shape.normals[i * 3]; val mz = shape.normals[i * 3 + 2]
            nx[i] = mx * c + mz * s; ny[i] = shape.normals[i * 3 + 1]; nz[i] = -mx * s + mz * c
        }
        sun()
        if (!wanted()) return false

        val t = tip * RAD
        val half = tan(13f * RAD)
        // Far enough away for the whole plane, whichever way it is turned.
        val far = max(max(12.5f, 5.7f / (half * width / height) + 1.6f), (5.4f * sin(t) + 1.2f) / half)
        val cy = sin(t) * far + lowest * 0.4f; val cz = cos(t) * far
        // The camera looks at the middle of the plane, a little below its centre.
        val dy = lowest * 0.42f - cy; val long = sqrt(dy * dy + cz * cz)
        val eye = Eye(cy, cz, -cz / long, dy / long, height / 2f / half, width / 2f, height / 2f)

        val pixels = width * height
        if (depth.size != pixels) {
            // All of them or none, should the memory run out halfway.
            rest()
            val a1 = FloatArray(pixels); val a2 = IntArray(pixels); val a3 = FloatArray(pixels); val a4 = IntArray(pixels)
            depth = a1; seen = a2; mirrorDepth = a3; mirrorSeen = a4
        }
        seen.fill(0); depth.fill(0f); mirrorSeen.fill(0); mirrorDepth.fill(0f)
        project(eye, true); raster(width, height, mirrorDepth, mirrorSeen)
        project(eye, false); raster(width, height, depth, seen)

        if (!wanted()) return false
        // Rows don't touch each other, so every core of the phone takes some.
        IntStream.range(0, height).parallel().forEach { row -> if (wanted()) row(row, width, eye, out) }
        return wanted()
    }

    private fun row(row: Int, width: Int, eye: Eye, out: IntArray) {
        for (col in 0 until width) {
            val at = row * width + col
            // The line of sight through this pixel.
            val u = (col + 0.5f - eye.mx) / eye.zoom; val v = (eye.my - row - 0.5f) / eye.zoom
            val ry = eye.sin + v * -eye.cos; val rz = eye.cos + v * eye.sin
            val tri = seen[at]
            out[at] = if (tri != 0) body(tri - 1, u, ry, rz, eye, false, 1f, 0) else {
                val down = if (ry < -1e-4f) (ground - eye.y) / ry else Float.MAX_VALUE
                val fx = u * down; val fz = eye.z + rz * down
                val floor = floorAt(fx, fz, down)
                val mirrored = mirrorSeen[at]
                if (mirrored != 0 && down < 60f) body(mirrored - 1, u, ry, rz, eye, true, if (dark) 0.24f else 0.16f, floor) else floor
            }
        }
    }

    /** Lets go of the work sheets, which are large, until the next picture. */
    fun rest() { depth = FloatArray(0); seen = IntArray(0); mirrorDepth = FloatArray(0); mirrorSeen = IntArray(0) }

    /** Where the camera is and which way it looks: along (0, [sin], [cos]), with up at right angles to that. */
    private class Eye(val y: Float, val z: Float, val cos: Float, val sin: Float, val zoom: Float, val mx: Float, val my: Float)

    private fun project(e: Eye, mirrored: Boolean) {
        for (i in 0 until n) {
            val py = (if (mirrored) 2 * ground - y[i] else y[i]) - e.y; val pz = z[i] - e.z
            val w = 1f / (py * e.sin + pz * e.cos)
            sx[i] = e.mx + x[i] * e.zoom * w
            sy[i] = e.my - (py * -e.cos + pz * e.sin) * e.zoom * w
            sw[i] = w
        }
    }

    /** Which triangle is in front in each pixel. */
    private fun raster(width: Int, height: Int, depth: FloatArray, seen: IntArray) {
        val k = shape.corners
        for (t in 0 until shape.triangles) {
            val a = k[t * 3]; val b = k[t * 3 + 1]; val c = k[t * 3 + 2]
            val ax = sx[a]; val ay = sy[a]; val bx = sx[b]; val by = sy[b]; val cx = sx[c]; val cy = sy[c]
            val area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay)
            if (abs(area) < 1e-6f) continue
            val left = max(0, ceil(min(ax, min(bx, cx)) - 0.5f).toInt()); val right = min(width - 1, floor(max(ax, max(bx, cx)) - 0.5f).toInt())
            val top = max(0, ceil(min(ay, min(by, cy)) - 0.5f).toInt()); val bottom = min(height - 1, floor(max(ay, max(by, cy)) - 0.5f).toInt())
            if (left > right || top > bottom) continue
            val one = 1f / area
            // Each corner's share of a pixel, and how the share changes from one pixel to the next.
            val bdx = (cy - ay) * one; val bdy = -(cx - ax) * one
            val cdx = -(by - ay) * one; val cdy = (bx - ax) * one
            for (row in top..bottom) {
                val py = row + 0.5f - ay; val px = left + 0.5f - ax
                var sb = px * bdx + py * bdy; var sc = px * cdx + py * cdy
                var at = row * width + left
                for (col in left..right) {
                    if (sb >= 0f && sc >= 0f && sb + sc <= 1f) {
                        val w = sw[a] + (sw[b] - sw[a]) * sb + (sw[c] - sw[a]) * sc
                        if (w > depth[at]) { depth[at] = w; seen[at] = t + 1 }
                    }
                    sb += bdx; sc += cdx; at++
                }
            }
        }
    }

    /** One pixel of the plane, laid over [under] as strongly as [strength]. */
    private fun body(t: Int, rx: Float, ry: Float, rz: Float, e: Eye, mirrored: Boolean, strength: Float, under: Int): Int {
        val a = shape.corners[t * 3]; val b = shape.corners[t * 3 + 1]; val c = shape.corners[t * 3 + 2]
        // For the reflection, the camera is the one that is mirrored, and the plane stays where it is.
        val oy = if (mirrored) 2 * ground - e.y else e.y; val ly = if (mirrored) -ry else ry
        // Where the line of sight meets the triangle, as shares of its corners.
        val ux = x[b] - x[a]; val uy = y[b] - y[a]; val uz = z[b] - z[a]
        val vx = x[c] - x[a]; val vy = y[c] - y[a]; val vz = z[c] - z[a]
        val hx = ly * vz - rz * vy; val hy = rz * vx - rx * vz; val hz = rx * vy - ly * vx
        val det = ux * hx + uy * hy + uz * hz
        val one = if (abs(det) < 1e-12f) 0f else 1f / det
        val tx = -x[a]; val ty = oy - y[a]; val tz = e.z - z[a]
        var sb = (tx * hx + ty * hy + tz * hz) * one
        val qx = ty * uz - tz * uy; val qy = tz * ux - tx * uz; val qz = tx * uy - ty * ux
        var sc = (rx * qx + ly * qy + rz * qz) * one
        sb = sb.coerceIn(0f, 1f); sc = sc.coerceIn(0f, 1f - sb)
        val sa = 1f - sb - sc

        val px = x[a] * sa + x[b] * sb + x[c] * sc; val py = y[a] * sa + y[b] * sb + y[c] * sc; val pz = z[a] * sa + z[b] * sb + z[c] * sc
        var mx = nx[a] * sa + nx[b] * sb + nx[c] * sc; var my = ny[a] * sa + ny[b] * sb + ny[c] * sc; var mz = nz[a] * sa + nz[b] * sb + nz[c] * sc
        val ml = 1f / sqrt(max(1e-9f, mx * mx + my * my + mz * mz)); mx *= ml; my *= ml; mz *= ml
        val sl = 1f / sqrt(rx * rx + ly * ly + rz * rz); val vx1 = -rx * sl; val vy1 = -ly * sl; val vz1 = -rz * sl
        var facing = mx * vx1 + my * vy1 + mz * vz1
        if (facing < 0f) { mx = -mx; my = -my; mz = -mz; facing = -facing }

        val m = shape.made[t].toInt(); val s = shape.stuff[m]
        var r = red[m]; var g = green[m]; var bl = blue[m]
        paints.getOrNull(s.picture)?.let { steps ->
            val u = shape.uvs[a * 2] * sa + shape.uvs[b * 2] * sb + shape.uvs[c * 2] * sc
            val v = shape.uvs[a * 2 + 1] * sa + shape.uvs[b * 2 + 1] * sb + shape.uvs[c * 2 + 1] * sc
            // The paint at about the size it is seen in, so that fine lines don't flicker.
            val seenAt = e.zoom * sl * 10f / (e.z + 1f) * 1.2f
            val step = steps.firstOrNull { it.width <= seenAt * 1.5f } ?: steps.last()
            val p = sample(step, u, v)
            r *= linear[p shr 16 and 255]; g *= linear[p shr 8 and 255]; bl *= linear[p and 255]
        }

        // The sun, where nothing of the plane itself stands in its way, and the soft light of the room.
        val sunny = max(0f, mx * SUN_X + my * SUN_Y + mz * SUN_Z)
        val direct = if (sunny > 0f) sunny * lit(px + mx * 0.05f, py + my * 0.05f, pz + mz * 0.05f) * (if (dark) 0.50f else 0.46f) else 0f
        val up = my * 0.5f + 0.5f
        val soft = if (dark) 0.06f + 0.26f * up * up + 0.10f * max(0f, mz) else 0.27f + 0.30f * up * up + 0.06f * max(0f, mz)
        val matt = 1f - s.metal
        var dr = r * matt * (soft * 0.96f + direct); var dg = g * matt * (soft + direct * 0.98f); var db = bl * matt * (soft * 1.08f + direct * 0.94f)

        // What the surface mirrors of the lamps.
        val qn = 2f * facing
        val bx = qn * mx - vx1; val by = qn * my - vy1; val bz = qn * mz - vz1
        val edge = (1f - facing).let { it * it * it * it * it }
        val shine = room(bx, by, bz, s.rough) * (1f - s.rough * 0.45f)
        val f = (1f - s.metal) * 0.04f
        val grey = f + (1f - f) * edge * (1f - s.rough * 0.7f) * matt
        dr += shine * (grey + r * s.metal); dg += shine * (grey + g * s.metal); db += shine * (grey * 1.05f + bl * s.metal)
        if (s.coat > 0f) {
            val coat = s.coat * (0.04f + 0.96f * edge) * room(bx, by, bz, 0.06f)
            dr += coat; dg += coat; db += coat * 1.04f
        }
        if (mirrored) {
            // The reflection fades with the height above the floor, and with the floor itself into the distance.
            val k = strength * (1f - (py - ground) / 4.2f).coerceIn(0f, 1f) * (1f - (e.z - pz - 14f) / 30f).coerceIn(0f, 1f)
            val ur = linear[under shr 16 and 255]; val ug = linear[under shr 8 and 255]; val ub = linear[under and 255]
            return pack(ur + (dr - ur) * k, ug + (dg - ug) * k, ub + (db - ub) * k)
        }
        return pack(dr, dg, db)
    }

    /** The lamps of the studio in one direction: a long one overhead, a strip in front, a cool one left and a warm one right. */
    private fun room(x: Float, y: Float, z: Float, rough: Float): Float {
        val soft = 0.03f + rough * 0.55f
        val base = if (dark) 0.05f + 0.10f * max(0f, y) else 0.42f + 0.22f * y
        val above = rise(0.86f - soft, 0.86f + soft * 0.5f, y) * (1f - rough * 0.35f)
        val strip = rise(0.26f - soft, 0.26f + soft * 0.3f, y) * (1f - rise(0.40f - soft * 0.3f, 0.40f + soft, y)) * (1f - rough) * (if (z > -0.2f) 1f else 0.35f)
        val left = rise(0.90f - soft, 0.97f, -x * 0.94f + y * 0.30f + z * 0.16f) * 0.8f
        val right = rise(0.92f - soft, 0.98f, x * 0.92f + y * 0.30f + z * 0.25f) * 0.65f
        return base + (above * 1.25f + strip * 0.8f + left + right) * (if (dark) 1f else 0.7f)
    }

    // The floor

    private fun floorAt(x: Float, z: Float, far: Float): Int {
        // A pool of light under the plane that runs out into the dark.
        val away = if (far == Float.MAX_VALUE) 1e9f else x * x + z * z * 0.8f
        val k = 1f / (1f + away / 46f)
        var r = linear[floorInk shr 16 and 255]; var g = linear[floorInk shr 8 and 255]; var b = linear[floorInk and 255]
        r += (linear[pool shr 16 and 255] - r) * k; g += (linear[pool shr 8 and 255] - g) * k; b += (linear[pool and 255] - b) * k
        if (away < 200f) {
            val shaded = 1f - shadeAt(x, z) * (if (dark) 0.78f else 0.46f)
            r *= shaded; g *= shaded; b *= shaded
        }
        return pack(r, g, b)
    }

    // The sun

    private val grid = SHADE / 2f
    private fun sunX(x: Float, y: Float) = (x - y * SUN_X / SUN_Y) * (SHADE / REACH) + grid
    private fun sunZ(z: Float, y: Float) = (z - y * SUN_Z / SUN_Y) * (SHADE / REACH) + grid

    /** Everything seen along the sun's rays: how high the plane is above each square of the floor, and the soft shadow. */
    private fun sun() {
        near.fill(-1e9f)
        val k = shape.corners
        for (t in 0 until shape.triangles) {
            val a = k[t * 3]; val b = k[t * 3 + 1]; val c = k[t * 3 + 2]
            val ax = sunX(x[a], y[a]); val ay = sunZ(z[a], y[a]); val bx = sunX(x[b], y[b]); val by = sunZ(z[b], y[b]); val cx = sunX(x[c], y[c]); val cy = sunZ(z[c], y[c])
            val area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay)
            if (abs(area) < 1e-6f) continue
            val one = 1f / area
            for (row in max(0, ceil(min(ay, min(by, cy)) - 0.5f).toInt())..min(SHADE - 1, floor(max(ay, max(by, cy)) - 0.5f).toInt()))
                for (col in max(0, ceil(min(ax, min(bx, cx)) - 0.5f).toInt())..min(SHADE - 1, floor(max(ax, max(bx, cx)) - 0.5f).toInt())) {
                    val px = col + 0.5f - ax; val py = row + 0.5f - ay
                    val sb = (px * (cy - ay) - py * (cx - ax)) * one; val sc = (py * (bx - ax) - px * (by - ay)) * one
                    if (sb < 0f || sc < 0f || sb + sc > 1f) continue
                    val high = y[a] + (y[b] - y[a]) * sb + (y[c] - y[a]) * sc
                    val at = row * SHADE + col
                    if (high > near[at]) near[at] = high
                }
        }
        for (i in near.indices) shade[i] = if (near[i] > -1e8f) 1f else 0f
        repeat(3) { smear(shade, spare, 1, SHADE); smear(spare, shade, SHADE, 1) }
    }

    /** A running average along the rows or the columns. */
    private fun smear(from: FloatArray, to: FloatArray, step: Int, line: Int) {
        val r = 7
        for (l in 0 until SHADE) {
            var sum = 0f
            for (i in 0..r) sum += from[l * line + i * step]
            for (i in 0 until SHADE) {
                to[l * line + i * step] = sum / (2 * r + 1)
                if (i + r + 1 < SHADE) sum += from[l * line + (i + r + 1) * step]
                if (i - r >= 0) sum -= from[l * line + (i - r) * step]
            }
        }
    }

    /** How much of the sun reaches a place on the plane, 0 to 1. */
    private fun lit(x: Float, y: Float, z: Float): Float {
        val u = sunX(x, y) - 0.5f; val v = sunZ(z, y) - 0.5f
        val col = floor(u).toInt(); val row = floor(v).toInt()
        if (col < 0 || row < 0 || col >= SHADE - 1 || row >= SHADE - 1) return 1f
        val fu = u - col; val fv = v - row
        fun open(c: Int, r: Int) = 1f - ((near[r * SHADE + c] - y - 0.03f) / 0.05f).coerceIn(0f, 1f)
        val top = open(col, row) * (1 - fu) + open(col + 1, row) * fu; val low = open(col, row + 1) * (1 - fu) + open(col + 1, row + 1) * fu
        return top * (1 - fv) + low * fv
    }

    private fun shadeAt(x: Float, z: Float): Float {
        val u = sunX(x, ground) - 0.5f; val v = sunZ(z, ground) - 0.5f
        val col = floor(u).toInt(); val row = floor(v).toInt()
        if (col < 0 || row < 0 || col >= SHADE - 1 || row >= SHADE - 1) return 0f
        val fu = u - col; val fv = v - row; val at = row * SHADE + col
        return (shade[at] * (1 - fu) + shade[at + 1] * fu) * (1 - fv) + (shade[at + SHADE] * (1 - fu) + shade[at + SHADE + 1] * fu) * fv
    }

    companion object {
        private const val RAD = (PI / 180).toFloat()
        private const val SHADE = 320
        private const val REACH = 19f
        private val sunLong = sqrt(3.5f * 3.5f + 12f * 12f + 4.5f * 4.5f)
        private val SUN_X = 3.5f / sunLong; private val SUN_Y = 12f / sunLong; private val SUN_Z = 4.5f / sunLong

        private val linear = FloatArray(256) { (it / 255f).let { c -> if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f) } }
        private val shown = IntArray(4097) { (it / 4096f).let { c -> ((if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1 / 2.4f) - 0.055f) * 255f + 0.5f).toInt().coerceIn(0, 255) } }

        // Bright parts ease towards white instead of being cut off.
        private fun tone(v: Float): Int = shown[((if (v < 0.7f) max(0f, v) else 0.7f + 0.3f * (1f - 1f / (1f + (v - 0.7f) / 0.3f))) * 4096f).toInt()]
        private fun pack(r: Float, g: Float, b: Float): Int = 0xFF shl 24 or (tone(r) shl 16) or (tone(g) shl 8) or tone(b)

        private fun rise(from: Float, to: Float, v: Float): Float { val t = ((v - from) / (to - from)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

        /** The picture, then half its size, and again. */
        private fun levels(p: Paint): List<Paint> = generateSequence(p) { q ->
            if (q.width < 128 || q.height < 32) null else Paint(q.width / 2, q.height / 2, IntArray(q.width / 2 * (q.height / 2)) { i ->
                val col = i % (q.width / 2) * 2; val row = i / (q.width / 2) * 2; val at = row * q.width + col
                val a = q.pixels[at]; val b = q.pixels[at + 1]; val c = q.pixels[at + q.width]; val d = q.pixels[at + q.width + 1]
                fun mix(s: Int) = ((a shr s and 255) + (b shr s and 255) + (c shr s and 255) + (d shr s and 255) + 2) / 4 shl s
                mix(16) or mix(8) or mix(0)
            })
        }.toList()

        private fun sample(p: Paint, u: Float, v: Float): Int {
            val fx = (u * p.width - 0.5f).coerceIn(0f, p.width - 1.001f); val fy = (v * p.height - 0.5f).coerceIn(0f, p.height - 1.001f)
            val col = fx.toInt(); val row = fy.toInt(); val at = row * p.width + col
            val ku = ((fx - col) * 256).toInt(); val kv = ((fy - row) * 256).toInt()
            val a = p.pixels[at]; val b = p.pixels[at + 1]; val c = p.pixels[at + p.width]; val d = p.pixels[at + p.width + 1]
            fun mix(s: Int): Int {
                val top = (a shr s and 255) * (256 - ku) + (b shr s and 255) * ku; val low = (c shr s and 255) * (256 - ku) + (d shr s and 255) * ku
                return (top * (256 - kv) + low * kv shr 16) shl s
            }
            return mix(16) or mix(8) or mix(0)
        }

        /** A picture half as wide and high, each pixel the average of four: smooth edges for a plane that stands still. */
        fun halve(from: IntArray, width: Int, height: Int, out: IntArray) {
            val w = width / 2
            for (row in 0 until height / 2) for (col in 0 until w) {
                val at = row * 2 * width + col * 2
                val a = from[at]; val b = from[at + 1]; val c = from[at + width]; val d = from[at + width + 1]
                fun mix(s: Int) = ((a shr s and 255) + (b shr s and 255) + (c shr s and 255) + (d shr s and 255) + 2) / 4 shl s
                out[row * w + col] = 0xFF shl 24 or mix(16) or mix(8) or mix(0)
            }
        }

        /** The airline's own colour for the tail and engines, otherwise a steady one made from its code, as in the iPhone and web apps. */
        fun tail(iata: String): Int {
            val code = iata.trim().uppercase()
            colours[code]?.let { return it }
            val h = code.fold(2_166_136_261u) { h, c -> (h xor c.code.toUInt()) * 16_777_619u }
            return hsl((h % 360u).toInt(), 0.45f, 0.38f)
        }

        private fun hsl(hue: Int, s: Float, l: Float): Int {
            val a = s * min(l, 1 - l)
            fun part(k: Int): Int { val v = (k + hue / 30f) % 12f; return ((l - a * max(-1f, min(min(v - 3f, 9f - v), 1f))) * 255f + 0.5f).toInt() }
            return part(0) shl 16 or (part(8) shl 8) or part(4)
        }

        private val colours = mapOf(
            "G9" to 0xC8102E, "EK" to 0xB5121B, "QR" to 0x5C0632, "EY" to 0x8C6A3F, "FZ" to 0x1E3D6B, "6E" to 0x1B2A7A,
            "AI" to 0xC8102E, "UK" to 0x5B2C6F, "SG" to 0xD4202C, "IX" to 0xE35205, "SV" to 0x006C35, "WY" to 0x7A1E2B,
            "GF" to 0x8C6A3F, "KU" to 0x1D3E7A, "J9" to 0x00A1DE, "UA" to 0x005DAA, "AA" to 0x0078D2, "DL" to 0xC01933,
            "WN" to 0x304CB2, "B6" to 0x003876, "AS" to 0x01426A, "AC" to 0xD22630, "BA" to 0x075AAA, "LH" to 0x05164D,
            "AF" to 0x002157, "KL" to 0x00A1DE, "TK" to 0xC70A0C, "SQ" to 0x1D2A5D, "CX" to 0x006564, "QF" to 0xE0001B,
            "NH" to 0x13448F, "JL" to 0xCC0000, "FR" to 0x073590, "U2" to 0xFF6600, "W6" to 0xC6007E, "VS" to 0xDA0530,
            "IB" to 0xD7192D, "LX" to 0xE2001A, "OS" to 0xE2001A, "AY" to 0x0B1560, "SK" to 0x000F65, "EI" to 0x007A53,
            "MH" to 0x0B3B7A, "TG" to 0x5C2D91, "KE" to 0x00A0DE, "OZ" to 0x9B2335, "CA" to 0xD7000F, "MU" to 0x1A3E85,
            "CZ" to 0x0A4F9B, "ET" to 0x078930,
        )
    }
}
