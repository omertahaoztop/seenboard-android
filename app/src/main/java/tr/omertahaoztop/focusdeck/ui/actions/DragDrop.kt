package tr.omertahaoztop.focusdeck.ui.actions

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tr.omertahaoztop.focusdeck.R
import tr.omertahaoztop.focusdeck.api.BoxView
import tr.omertahaoztop.focusdeck.api.Item
import tr.omertahaoztop.focusdeck.board.BoxState

private const val RANK_BOX = 0
private const val RANK_HEADER = 1
private const val RANK_ROW = 2
private const val CLICK_GUARD_MILLIS = 150L

internal class DropTarget(val boxId: String, val itemId: String?, val rank: Int, val coords: LayoutCoordinates)

data class ActiveDrag(val boxId: String, val item: Item, val pointer: Offset)

@Stable
class DragState {
    private val targets = mutableMapOf<Any, DropTarget>()

    var active by mutableStateOf<ActiveDrag?>(null)
        private set
    var hoverBox by mutableStateOf<String?>(null)
        private set

    internal fun register(key: Any, target: DropTarget) {
        targets[key] = target
    }

    internal fun unregister(key: Any) {
        targets.remove(key)
    }

    internal fun hit(at: Offset): DropTarget? = targets.values
        .filter { it.coords.isAttached && it.coords.boundsInRoot().contains(at) }
        .maxByOrNull { it.rank }

    fun start(boxId: String, item: Item, at: Offset) {
        active = ActiveDrag(boxId, item, at)
        hoverBox = hit(at)?.boxId
    }

    fun move(at: Offset) {
        val drag = active ?: return
        active = drag.copy(pointer = at)
        hoverBox = hit(at)?.boxId
    }

    internal fun finish(): DropTarget? {
        val drag = active ?: return null
        val target = hit(drag.pointer)
        active = null
        hoverBox = null
        return target
    }

    /** Only the row that started the drag may end it; other rows leaving composition must not. */
    fun cancel(boxId: String, itemId: String) {
        val drag = active ?: return
        if (drag.boxId != boxId || drag.item.id != itemId) return
        active = null
        hoverBox = null
    }

    fun dimmed(box: BoxView): Boolean =
        active?.let { it.boxId != box.id && box.describe?.acceptsDrop != true } ?: false

    fun framed(box: BoxView): Boolean =
        active?.let { it.boxId != box.id && box.describe?.acceptsDrop == true } ?: false
}

class ItemActions(
    val drag: DragState,
    val boxes: Map<String, BoxState>,
    val profileBoxes: List<BoxView>,
    val onDone: (String, String) -> Unit,
    val onDrop: (String, String, String) -> Unit,
    val onReorder: (String, String, Int) -> Unit,
    val onMove: (String, String) -> Unit,
)

@Composable
internal fun Modifier.dropTarget(state: DragState, key: Any, boxId: String, itemId: String?, rank: Int): Modifier {
    DisposableEffect(state, key) { onDispose { state.unregister(key) } }
    return onGloballyPositioned { state.register(key, DropTarget(boxId, itemId, rank, it)) }
}

@Composable
internal fun Modifier.boxDropTarget(state: DragState, boxId: String): Modifier =
    dropTarget(state, "box:$boxId", boxId, null, RANK_BOX)

@Composable
internal fun Modifier.headerDropTarget(state: DragState, boxId: String): Modifier =
    dropTarget(state, "header:$boxId", boxId, null, RANK_HEADER)

@Composable
fun DropMarkers(drag: DragState, box: BoxView) {
    if (drag.dimmed(box)) Box(Modifier.testTag("drop-dim"))
}

@Composable
fun Modifier.dropFrame(drag: DragState, box: BoxView): Modifier = when {
    drag.dimmed(box) -> alpha(0.4f)
    drag.framed(box) -> border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
    else -> this
}

@Composable
fun ActionableRow(
    box: BoxState,
    item: Item,
    actions: ItemActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val boxId = box.box.id
    val drag = actions.drag
    val current by rememberUpdatedState(actions)
    val currentBox by rememberUpdatedState(box)
    val canDone = box.box.describe?.actions?.contains("done") == true
    val canMove = canMoveFrom(actions.profileBoxes, boxId)
    val hasMenu by rememberUpdatedState(canDone || canMove)
    var menu by remember { mutableStateOf(false) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var suppressClick by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val slop = LocalViewConfiguration.current.touchSlop

    Box(
        modifier
            .dropTarget(drag, "row:$boxId:${item.id}", boxId, item.id, RANK_ROW)
            .onGloballyPositioned { coords = it }
            .clickable { if (!suppressClick) onClick() }
            .pointerInput(boxId, item.id) {
                fun root(local: Offset) = coords?.takeIf { it.isAttached }?.localToRoot(local) ?: local
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                    suppressClick = true
                    current.drag.start(boxId, item, root(press.position))
                    var travelled = 0f
                    var released = false
                    try {
                        while (!released) {
                            // Initial pass, so the swipe-to-done child sees the moves as taken and never starts.
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                .firstOrNull { it.id == press.id } ?: break
                            released = change.changedToUpIgnoreConsumed()
                            if (!released) {
                                travelled += change.positionChangeIgnoreConsumed().getDistance()
                                current.drag.move(root(change.position))
                            }
                            change.consume()
                        }
                    } finally {
                        if (released) {
                            val target = current.drag.finish()
                            if (travelled > slop) resolveDrop(current, currentBox, item, target) else menu = hasMenu
                        } else {
                            current.drag.cancel(boxId, item.id)
                        }
                        scope.launch { delay(CLICK_GUARD_MILLIS); suppressClick = false }
                    }
                }
            },
    ) {
        SwipeDone(enabled = canDone, onDone = { actions.onDone(boxId, item.id) }) { content() }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (canDone) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.detail_done)) },
                    onClick = { menu = false; actions.onDone(boxId, item.id) },
                )
            }
            if (canMove) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.detail_move)) },
                    onClick = { menu = false; actions.onMove(boxId, item.id) },
                )
            }
        }
    }
}

private fun resolveDrop(actions: ItemActions, box: BoxState, item: Item, target: DropTarget?) {
    target ?: return
    val boxId = box.box.id
    if (target.boxId != boxId) {
        actions.onDrop(boxId, item.id, target.boxId)
        return
    }
    val over = target.itemId ?: return
    if (over == item.id || box.box.describe?.actions?.contains("reorder") != true) return
    val position = box.items.indexOfFirst { it.id == over }
    if (position >= 0) actions.onReorder(boxId, item.id, position)
}

@Composable
fun DragGhost(drag: DragState, origin: Offset) {
    val active = drag.active ?: return
    val at = active.pointer - origin
    Surface(
        Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }.alpha(0.6f).clearAndSetSemantics {},
        shape = MaterialTheme.shapes.small,
        tonalElevation = 6.dp,
    ) {
        Text(active.item.title, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), maxLines = 1)
    }
}
