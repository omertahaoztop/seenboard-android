package tr.omertahaoztop.seenboard.board

import tr.omertahaoztop.seenboard.api.BoxView

data class GridSpec(val columns: Int, val rows: Int, val emptyColumns: Set<Int>)

fun gridSpec(boxes: List<BoxView>): GridSpec {
    val columns = boxes.maxOfOrNull { it.col + it.width } ?: 0
    val rows = boxes.maxOfOrNull { it.row + it.height } ?: 0
    val used = boxes.flatMap { it.col until it.col + it.width }.toSet()
    return GridSpec(columns, rows, (0 until columns).filter { it !in used }.toSet())
}

fun useGrid(widthDp: Float, heightDp: Float): Boolean = widthDp >= 600f && heightDp >= 480f

fun rowHeightDp(availableDp: Float, rows: Int): Float = maxOf(availableDp / rows, 112f)
