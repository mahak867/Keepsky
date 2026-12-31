package app.keepsky.core.friends

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InviteQrTest {
    private fun drawn(q: InviteQr) = (0 until q.size).joinToString("\n") { y -> (0 until q.size).joinToString("") { x -> if (q.isDark(x, y)) "#" else "." } }

    /** This very pattern was read back by another program's reader (ZXing) when it was written, without one error to correct. */
    @Test fun `an invite's address, as a camera reads it`() = assertEquals(
        """
            #######..##..#.#####..#######
            #.....#..###.#.#.#....#.....#
            #.###.#.##.#..##..###.#.###.#
            #.###.#.##..#...##....#.###.#
            #.###.#.#.##.#.###.##.#.###.#
            #.....#.#.#..####.#.#.#.....#
            #######.#.#.#.#.#.#.#.#######
            ........######.#..##.........
            #.#####...#...####.#..#####..
            ...##...###.#..###.##.###...#
            ###...###......#..#.##..#....
            ###.......#.#.#.......#.##.#.
            ..#.#.#.#.#.#..###.....#.##..
            #..##...###.###..#.######...#
            #.#..##.##...######..######..
            ..#....#######.##.#...###..#.
            ...####..####.#..###.....##..
            #...##.####.#..######.###.#.#
            #.#..####..##..###..#####.#..
            #..#.#.###..#.#.#......##..#.
            #.###.###..#...###..#####.###
            ........#..#.##...#.#...#####
            #######...#..###.#.##.#.###..
            #.....#.#.####....###...#....
            #.###.#.#...#.#####.#####.#..
            #.###.#.###.##.#####.#...####
            #.###.#.#....###.#.#########.
            #.....#..##.##.#....#.##.#.#.
            #######.#...##.....#.##...#..
        """.trimIndent(),
        drawn(InviteQr.of("https://keepsky.mahakf.xyz/f/HR7M2QXK")!!),
    )

    @Test fun `grows with the address and says when it is too long`() {
        assertEquals(listOf(21, 29, 33, 37, 41, 41), listOf(8, 37, 62, 80, 106, 134).map { InviteQr.of("x".repeat(it))!!.size })
        assertNull(InviteQr.of("x".repeat(135)))
    }
}
