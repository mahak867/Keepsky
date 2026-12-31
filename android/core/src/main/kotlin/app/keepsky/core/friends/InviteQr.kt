package app.keepsky.core.friends

/**
 * An address or a key as a QR code (ISO/IEC 18004), so another phone's camera can read it. Only what that needs: bytes,
 * the medium error correction that a photo of a screen wants, and codes up to version 6, which hold 106 characters. The
 * long link of a live page gets the low correction there, which holds 134.
 */
class InviteQr private constructor(val size: Int, private val dark: BooleanArray) {
    fun isDark(x: Int, y: Int): Boolean = dark[y * size + x]

    private class Shape(val version: Int, val blocks: Int, val data: Int, val check: Int, val low: Boolean = false)

    companion object {
        /** How many blocks, and the data and check bytes in each. */
        private val shapes = listOf(Shape(1, 1, 16, 10), Shape(2, 1, 28, 16), Shape(3, 1, 44, 26), Shape(4, 2, 32, 18), Shape(5, 2, 43, 24), Shape(6, 4, 27, 16), Shape(6, 2, 68, 18, low = true))

        /** Null when [text] is too long for the sizes here. */
        fun of(text: String): InviteQr? {
            val bytes = text.toByteArray(Charsets.UTF_8)
            val shape = shapes.firstOrNull { bytes.size + 2 <= it.blocks * it.data } ?: return null
            val words = interleaved(bytes, shape)
            return (0..7).map { Drawing(shape.version, shape.low, it).apply { fill(words) } }.minByOrNull { it.penalty() }?.let { InviteQr(it.size, it.dark) }
        }

        private fun interleaved(bytes: ByteArray, shape: Shape): IntArray {
            val room = shape.blocks * shape.data
            val bits = StringBuilder()
            fun put(value: Int, length: Int) { for (i in length - 1 downTo 0) bits.append(if (value shr i and 1 == 1) '1' else '0') }
            put(0b0100, 4)
            put(bytes.size, 8)
            bytes.forEach { put(it.toInt() and 0xFF, 8) }
            repeat(minOf(4, room * 8 - bits.length)) { bits.append('0') }
            while (bits.length % 8 != 0) bits.append('0')
            val data = bits.chunked(8) { it.toString().toInt(2) }.toMutableList()
            var pad = 0
            while (data.size < room) data += if (pad++ % 2 == 0) 0xEC else 0x11
            val blocks = data.chunked(shape.data)
            val checks = blocks.map { Field.check(it, shape.check) }
            return ((0 until shape.data).flatMap { i -> blocks.map { it[i] } } + (0 until shape.check).flatMap { i -> checks.map { it[i] } }).toIntArray()
        }
    }

    /** Reed-Solomon check bytes, over the field QR codes use. */
    private object Field {
        private val exp = IntArray(512)
        private val log = IntArray(256)

        init {
            var x = 1
            for (i in 0 until 255) {
                exp[i] = x
                log[x] = i
                x = x shl 1
                if (x > 255) x = x xor 0x11D
            }
            for (i in 255 until 512) exp[i] = exp[i - 255]
        }

        private fun times(a: Int, b: Int) = if (a == 0 || b == 0) 0 else exp[log[a] + log[b]]

        fun check(data: List<Int>, count: Int): List<Int> {
            var generator = intArrayOf(1)
            for (i in 0 until count) {
                val next = IntArray(generator.size + 1)
                generator.forEachIndexed { k, g ->
                    next[k] = next[k] xor g
                    next[k + 1] = next[k + 1] xor times(g, exp[i])
                }
                generator = next
            }
            val rest = IntArray(count)
            for (d in data) {
                val lead = d xor rest[0]
                for (k in 0 until count) rest[k] = (if (k + 1 < count) rest[k + 1] else 0) xor times(generator[k + 1], lead)
            }
            return rest.toList()
        }
    }

    /** One code drawn with one of the eight masks. */
    private class Drawing(version: Int, private val low: Boolean, private val mask: Int) {
        val size = 17 + 4 * version
        val dark = BooleanArray(size * size)
        /** Part of the pattern a camera finds the code by, not data. */
        private val fixed = BooleanArray(size * size)

        init {
            for (i in 0 until size) {
                fix(6, i, i % 2 == 0)
                fix(i, 6, i % 2 == 0)
            }
            for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) for (dy in -4..4) for (dx in -4..4) {
                val ring = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                if (cx + dx in 0 until size && cy + dy in 0 until size) fix(cx + dx, cy + dy, ring != 2 && ring != 4)
            }
            if (version > 1) for (dy in -2..2) for (dx in -2..2) {
                fix(size - 7 + dx, size - 7 + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
            }
            format()
        }

        private fun fix(x: Int, y: Int, on: Boolean) {
            dark[y * size + x] = on
            fixed[y * size + x] = true
        }

        /** Which correction and mask were used, twice, with a check of its own. */
        private fun format() {
            // 00 stands for medium and 01 for low.
            val kind = if (low) 8 or mask else mask
            var rest = kind
            repeat(10) { rest = (rest shl 1) xor ((rest ushr 9) * 0x537) }
            val bits = (kind shl 10 or rest) xor 0x5412
            fun on(i: Int) = bits ushr i and 1 == 1
            for (i in 0..5) fix(8, i, on(i))
            fix(8, 7, on(6))
            fix(8, 8, on(7))
            fix(7, 8, on(8))
            for (i in 9..14) fix(14 - i, 8, on(i))
            for (i in 0..7) fix(size - 1 - i, 8, on(i))
            for (i in 8..14) fix(8, size - 15 + i, on(i))
            fix(8, size - 8, true)
        }

        fun fill(words: IntArray) {
            var i = 0
            var right = size - 1
            var up = true
            while (right >= 1) {
                // The upright timing line has no data in it.
                if (right == 6) right = 5
                for (step in 0 until size) for (x in listOf(right, right - 1)) {
                    val y = if (up) size - 1 - step else step
                    if (fixed[y * size + x]) continue
                    val on = i < words.size * 8 && words[i / 8] ushr (7 - i % 8) and 1 == 1
                    dark[y * size + x] = on != flips(x, y)
                    i++
                }
                up = !up
                right -= 2
            }
        }

        private fun flips(x: Int, y: Int): Boolean = when (mask) {
            0 -> (x + y) % 2 == 0
            1 -> y % 2 == 0
            2 -> x % 3 == 0
            3 -> (x + y) % 3 == 0
            4 -> (x / 3 + y / 2) % 2 == 0
            5 -> x * y % 2 + x * y % 3 == 0
            6 -> (x * y % 2 + x * y % 3) % 2 == 0
            else -> ((x + y) % 2 + x * y % 3) % 2 == 0
        }

        /** The standard's measure of how hard the pattern is to read; the mask with the least wins. */
        fun penalty(): Int {
            var sum = 0
            val lines = (0 until size).flatMap { a -> listOf(BooleanArray(size) { dark[a * size + it] }, BooleanArray(size) { dark[it * size + a] }) }
            for (line in lines) {
                var run = 1
                for (i in 1..size) {
                    if (i < size && line[i] == line[i - 1]) { run++; continue }
                    if (run >= 5) sum += run - 2
                    run = 1
                }
                val text = String(CharArray(size) { if (line[it]) '1' else '0' })
                for (like in FINDERS) sum += 40 * text.windowed(like.length).count { it == like }
            }
            for (y in 0 until size - 1) for (x in 0 until size - 1) {
                val on = dark[y * size + x]
                if (dark[y * size + x + 1] == on && dark[(y + 1) * size + x] == on && dark[(y + 1) * size + x + 1] == on) sum += 3
            }
            val share = dark.count { it } * 100 / dark.size
            return sum + kotlin.math.abs(share - 50) / 5 * 10
        }

        private companion object { val FINDERS = listOf("10111010000", "00001011101") }
    }
}
