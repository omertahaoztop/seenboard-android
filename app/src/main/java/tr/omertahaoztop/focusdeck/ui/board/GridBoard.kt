package tr.omertahaoztop.focusdeck.ui.board

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.ZonedDateTime
import tr.omertahaoztop.focusdeck.api.Item
import tr.omertahaoztop.focusdeck.api.ProfileView
import tr.omertahaoztop.focusdeck.board.BoxState
import tr.omertahaoztop.focusdeck.ui.actions.ActionableRow
import tr.omertahaoztop.focusdeck.ui.actions.DropMarkers
import tr.omertahaoztop.focusdeck.ui.actions.ItemActions
import tr.omertahaoztop.focusdeck.ui.actions.boxDropTarget
import tr.omertahaoztop.focusdeck.ui.actions.dropFrame
import tr.omertahaoztop.focusdeck.board.gridSpec
import tr.omertahaoztop.focusdeck.board.rowHeightDp

private const val EMPTY_COLUMN_DP = 8

@Composable
internal fun GridBoard(
    profile: ProfileView,
    boxes: Map<String, BoxState>,
    now: ZonedDateTime,
    onItem: (String, Item) -> Unit,
    modifier: Modifier = Modifier,
    itemActions: ItemActions? = null,
) {
    val placed = profile.boxes
    if (placed.isEmpty()) return
    val spec = gridSpec(placed)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { rowHeightDp(maxHeight.value, spec.rows).dp.roundToPx() }
        val gapPx = with(androidx.compose.ui.platform.LocalDensity.current) { EMPTY_COLUMN_DP.dp.roundToPx() }
        Layout(
            content = {
                placed.forEach { b ->
                    key(b.id) {
                        val state = boxes[b.id] ?: BoxState(b)
                        GridBox(state, now, onItem, itemActions, Modifier.testTag("box-${b.id}"))
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("grid"),
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val full = (spec.columns - spec.emptyColumns.size).coerceAtLeast(1)
            val unit = (width - gapPx * spec.emptyColumns.size) / full
            val starts = IntArray(spec.columns + 1)
            for (c in 0 until spec.columns) {
                val w = if (c in spec.emptyColumns) gapPx else unit
                starts[c + 1] = starts[c] + w
            }
            starts[spec.columns] = width.coerceAtLeast(starts[spec.columns])
            val placeables = measurables.mapIndexed { i, m ->
                val b = placed[i]
                val left = starts[b.col]
                val right = if (b.col + b.width >= spec.columns) width else starts[b.col + b.width]
                m.measure(
                    androidx.compose.ui.unit.Constraints.fixed(
                        (right - left).coerceAtLeast(0),
                        b.height * rowPx,
                    ),
                )
            }
            layout(width, spec.rows * rowPx) {
                placeables.forEachIndexed { i, p -> p.place(starts[placed[i].col], placed[i].row * rowPx) }
            }
        }
    }
}

@Composable
private fun GridBox(state: BoxState, now: ZonedDateTime, onItem: (String, Item) -> Unit, itemActions: ItemActions?, modifier: Modifier) {
    val box = state.box
    val listState = rememberSaveable(box.id, saver = LazyListState.Saver) { LazyListState() }
    val dragModifier = if (itemActions == null) Modifier else Modifier.boxDropTarget(itemActions.drag, box.id).dropFrame(itemActions.drag, box)
    Surface(
        modifier.padding(4.dp).then(dragModifier),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 2.dp,
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                Text(box.title, style = MaterialTheme.typography.titleSmall)
                Counts(state.visibleCount(), state.overdueCount())
                if (itemActions != null) DropMarkers(itemActions.drag, box)
            }
            if (box.describe != null) {
                val faded = if (state.stale) Modifier.alpha(0.5f) else Modifier
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
                    items(state.items.filter { it.id !in state.hidden }, key = { it.id }) { item ->
                        if (itemActions == null) {
                            ItemRow(item, now, faded.clickable { onItem(box.id, item) })
                        } else {
                            ActionableRow(state, item, itemActions, onClick = { onItem(box.id, item) }) {
                                ItemRow(item, now, faded)
                            }
                        }
                    }
                }
            }
            state.error?.let { ErrorLine(it) }
        }
    }
}
