package app.keepsky.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

/** [main] with [side] at the far end, on one bottom line. Where both don't fit whole, [side] goes under it instead. */
@Composable
fun SideOrUnder(side: (@Composable () -> Unit)?, modifier: Modifier = Modifier, gap: Dp = 12.dp, main: @Composable () -> Unit) {
    if (side == null) return Layout(main, modifier) { all, room ->
        val placed = all.map { it.measure(room.copy(minHeight = 0)) }
        layout(room.maxWidth, placed.maxOfOrNull { it.height } ?: 0) { placed.forEach { it.placeRelative(0, 0) } }
    }
    Layout(listOf(main, side), modifier) { (mains, sides), room ->
        val space = gap.roundToPx()
        val wants = mains.maxOf { it.maxIntrinsicWidth(Constraints.Infinity) }
        val end = sides.first().measure(Constraints(maxWidth = room.maxWidth))
        val beside = wants + space + end.width <= room.maxWidth
        val free = Constraints(maxWidth = room.maxWidth)
        val start = mains.first().measure(if (beside) free.offset(horizontal = -(end.width + space)) else free)
        val height = if (beside) maxOf(start.height, end.height) else start.height + space + end.height
        layout(room.maxWidth, height) {
            start.placeRelative(0, if (beside) height - start.height else 0)
            end.placeRelative(if (beside) room.maxWidth - end.width else 0, height - end.height)
        }
    }
}
