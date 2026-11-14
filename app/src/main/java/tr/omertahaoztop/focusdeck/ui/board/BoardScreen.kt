package tr.omertahaoztop.focusdeck.ui.board

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.ZonedDateTime
import tr.omertahaoztop.focusdeck.R
import kotlinx.coroutines.launch
import tr.omertahaoztop.focusdeck.board.BoardMessage
import tr.omertahaoztop.focusdeck.board.BoardState
import tr.omertahaoztop.focusdeck.ui.actions.DragGhost
import tr.omertahaoztop.focusdeck.ui.actions.DragState
import tr.omertahaoztop.focusdeck.ui.actions.ItemActions
import tr.omertahaoztop.focusdeck.ui.actions.MoveDialog
import tr.omertahaoztop.focusdeck.ui.actions.canMoveFrom
import tr.omertahaoztop.focusdeck.ui.capture.CaptureFab
import tr.omertahaoztop.focusdeck.ui.capture.CaptureHandle
import tr.omertahaoztop.focusdeck.ui.capture.CaptureSheet
import tr.omertahaoztop.focusdeck.ui.capture.CaptureUiState
import tr.omertahaoztop.focusdeck.ui.capture.FailedNotesDialog
import tr.omertahaoztop.focusdeck.ui.capture.QueueLine
import tr.omertahaoztop.focusdeck.ui.capture.rememberCaptureUiState
import tr.omertahaoztop.focusdeck.board.BoardViewModel
import tr.omertahaoztop.focusdeck.board.useGrid
import tr.omertahaoztop.focusdeck.settings.UiPrefs
import tr.omertahaoztop.focusdeck.ui.detail.ItemDetail
import tr.omertahaoztop.focusdeck.ui.failureText

data class BoardActions(
    val onSettings: () -> Unit,
    val onTab: (String) -> Unit,
    val onCollapse: (String, Boolean) -> Unit,
    val onAuthLost: () -> Unit,
)

@Composable
fun BoardScreen(
    vm: BoardViewModel,
    ui: UiPrefs,
    actions: BoardActions,
    openItem: Pair<String, String>?,
    onOpenItemHandled: () -> Unit = {},
    capture: CaptureHandle? = null,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val undoBar = remember { SnackbarHostState() }
    val latest by rememberUpdatedState(state)
    val activity = LocalActivity.current
    // A configuration change rebuilds the screen around the same view model; the undo window stays open.
    fun leave() = vm.stop(flush = activity?.isChangingConfigurations != true)
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.start() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { leave() }
    DisposableEffect(vm) { onDispose { leave() } }
    LaunchedEffect(vm) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.authLost.collect { actions.onAuthLost() }
        }
    }

    val pending = state.pendingDone
    val doneText = pending?.let { stringResource(R.string.board_done, it.item.title) }
    val undoLabel = stringResource(R.string.board_undo)
    LaunchedEffect(pending) {
        if (doneText == null) return@LaunchedEffect
        val result = undoBar.showSnackbar(message = doneText, actionLabel = undoLabel, duration = SnackbarDuration.Indefinite)
        if (result == SnackbarResult.ActionPerformed) vm.undoDone()
    }

    val message = state.message
    val messageText = message?.let { messageText(it) }
    val retryLabel = stringResource(R.string.board_retry)
    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        if (messageText != null) {
            val retry = (message as? BoardMessage.ActionFailed)?.retry
            val result = snackbar.showSnackbar(
                message = messageText,
                actionLabel = retry?.let { retryLabel },
                duration = if (retry != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) retry?.invoke()
        }
        vm.messageShown(message)
    }

    class Sent(val title: String, val boxTitle: String)
    var sent by remember { mutableStateOf<Sent?>(null) }
    val sentText = sent?.let { stringResource(R.string.capture_sent, it.title, it.boxTitle) }
    LaunchedEffect(sent) {
        if (sentText != null) snackbar.showSnackbar(sentText)
    }
    val queuedText = stringResource(R.string.capture_queued)
    val captureState = capture?.let { handle ->
        rememberCaptureUiState(
            handle,
            onSent = { response ->
                vm.refreshBox(response.boxId)
                sent = Sent(response.item.title, latest.boxes[response.boxId]?.box?.title ?: response.boxId)
            },
            onQueued = { scope.launch { snackbar.showSnackbar(queuedText) } },
            onAuthLost = actions.onAuthLost,
        )
    }

    BoardContent(
        state = state,
        ui = ui,
        actions = actions,
        openItem = openItem,
        onOpenItemHandled = onOpenItemHandled,
        onRefresh = vm::refreshAll,
        onDone = vm::requestDone,
        onDrop = vm::drop,
        onReorder = vm::reorder,
        snackbar = snackbar,
        undoBar = undoBar,
        capture = captureState,
    )
}

@Composable
internal fun messageText(message: BoardMessage): String? = when (message) {
    is BoardMessage.Done -> null
    is BoardMessage.DoneFailed -> stringResource(R.string.board_done_failed, message.title, failureText(message.failure))
    is BoardMessage.DoneUncertain -> stringResource(R.string.board_done_uncertain)
    is BoardMessage.DoneUnconfirmed -> stringResource(R.string.board_done_unconfirmed)
    is BoardMessage.DropRejected -> stringResource(R.string.board_drop_rejected, message.boxTitle)
    is BoardMessage.ActionFailed -> failureText(message.failure)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BoardContent(
    state: BoardState,
    ui: UiPrefs,
    actions: BoardActions,
    openItem: Pair<String, String>?,
    onOpenItemHandled: () -> Unit = {},
    onRefresh: () -> Unit,
    onDone: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    onDrop: (String, String, String) -> Unit = { _, _, _ -> },
    onReorder: (String, String, Int) -> Unit = { _, _, _ -> },
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    undoBar: SnackbarHostState = remember { SnackbarHostState() },
    capture: CaptureUiState? = null,
    clock: () -> ZonedDateTime = ZonedDateTime::now,
) {
    val sizeClass = currentWindowAdaptiveInfo().windowSizeClass
    val grid = useGrid(sizeClass.minWidthDp.toFloat(), sizeClass.minHeightDp.toFloat())
    var now by remember { mutableStateOf(clock()) }
    LaunchedEffect(state.boxes) { now = clock() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { now = clock() }

    var detailBox by rememberSaveable { mutableStateOf<String?>(null) }
    var detailItem by rememberSaveable { mutableStateOf<String?>(null) }
    var moving by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    val drag = remember { DragState() }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    val profileBoxes = state.profile?.boxes.orEmpty()
    val itemActions = remember(drag, profileBoxes, onDone, onDrop, onReorder) {
        ItemActions(
            drag = drag,
            profileBoxes = profileBoxes,
            onDone = onDone,
            onDrop = onDrop,
            onReorder = onReorder,
            onMove = { b, i -> moving = b to i },
        )
    }

    val openHandled by rememberUpdatedState(onOpenItemHandled)
    LaunchedEffect(openItem, state.boxes) {
        val target = openItem ?: return@LaunchedEffect
        if (state.boxes[target.first]?.items?.any { it.id == target.second } == true) {
            detailBox = target.first
            detailItem = target.second
            openHandled()
        }
    }

    val boxState = detailBox?.let { state.boxes[it] }
    val shown = boxState?.items?.firstOrNull { it.id == detailItem }
    LaunchedEffect(boxState, shown) {
        if (detailBox != null && boxState != null && shown == null) {
            detailBox = null
            detailItem = null
        }
    }
    fun close() {
        detailBox = null
        detailItem = null
    }

    val showDetail = boxState != null && shown != null
    val fullPage = showDetail && !grid
    BackHandler(enabled = fullPage) { close() }

    val detailContent: @Composable () -> Unit = {
        if (boxState != null && shown != null) {
            val box = boxState.box
            ItemDetail(
                boxTitle = box.title,
                item = shown,
                canDone = box.describe?.actions?.contains("done") == true,
                canMove = canMoveFrom(profileBoxes, box.id),
                onDone = {
                    onDone(box.id, shown.id)
                    close()
                },
                onMove = {
                    moving = box.id to shown.id
                    close()
                },
            )
        }
    }

    Box(modifier.onGloballyPositioned { rootOrigin = it.positionInRoot() }) {
    Scaffold(
        snackbarHost = {
            Column {
                SnackbarHost(snackbar)
                SnackbarHost(undoBar)
            }
        },
        floatingActionButton = { if (capture != null && !fullPage) CaptureFab(capture::open) },
        topBar = {
            if (!fullPage) {
                TopAppBar(
                    title = { Text(state.profile?.name.orEmpty()) },
                    actions = {
                        if (grid) TextButton(onClick = onRefresh) { Text(stringResource(R.string.board_refresh)) }
                        TextButton(onClick = actions.onSettings) { Text(stringResource(R.string.open_settings)) }
                    },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (fullPage) {
                TextButton(onClick = ::close, Modifier.padding(horizontal = 8.dp)) {
                    Text(stringResource(R.string.detail_back))
                }
                detailContent()
                return@Column
            }
            state.unreachable?.let { failure ->
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.board_unreachable, failureText(failure)),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    )
                    TextButton(
                        onClick = onRefresh,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
                    ) { Text(stringResource(R.string.board_retry)) }
                }
            }
            if (capture != null) QueueLine(capture.notes, onFailedClick = { capture.failedOpen = true })
            val profile = state.profile
            if (profile == null) {
                Skeletons()
            } else if (profile.boxes.isEmpty()) {
                EmptyProfile(onRefresh)
            } else if (grid) {
                GridBoard(profile, state.boxes, now, { b, i -> detailBox = b; detailItem = i.id }, Modifier.weight(1f), itemActions)
            } else {
                ListBoard(
                    profile, state.boxes, ui, now,
                    refreshing = state.loadingProfile,
                    onRefresh = onRefresh,
                    onTab = actions.onTab,
                    onCollapse = actions.onCollapse,
                    onItem = { b, i -> detailBox = b; detailItem = i.id },
                    modifier = Modifier.weight(1f),
                    itemActions = itemActions,
                )
            }
        }
    }
    DragGhost(drag, rootOrigin)
    }

    moving?.let { (fromBox, itemId) ->
        MoveDialog(
            boxes = profileBoxes,
            fromBoxId = fromBox,
            onPick = { to ->
                moving = null
                onDrop(fromBox, itemId, to)
            },
            onDismiss = { moving = null },
        )
    }
    if (capture != null) {
        if (capture.sheetOpen) CaptureSheet(capture)
        if (capture.failedOpen) {
            FailedNotesDialog(
                notes = capture.notes,
                onEdit = capture::edit,
                onDelete = capture::delete,
                onDismiss = { capture.failedOpen = false },
            )
        }
    }

    if (showDetail && grid) {
        ModalBottomSheet(
            onDismissRequest = ::close,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) { detailContent() }
    }
}

@Composable
private fun Skeletons() {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(3) {
            Column(
                Modifier.fillMaxWidth().height(96.dp).testTag("skeleton").clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {}
        }
    }
}

@Composable
private fun EmptyProfile(onRefresh: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.board_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onRefresh) { Text(stringResource(R.string.board_refresh)) }
    }
}
