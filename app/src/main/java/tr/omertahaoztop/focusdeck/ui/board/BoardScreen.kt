package tr.omertahaoztop.focusdeck.ui.board

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import tr.omertahaoztop.focusdeck.board.BoardState
import tr.omertahaoztop.focusdeck.board.BoardViewModel
import tr.omertahaoztop.focusdeck.board.useGrid
import tr.omertahaoztop.focusdeck.settings.UiPrefs
import tr.omertahaoztop.focusdeck.ui.detail.ItemDetail
import tr.omertahaoztop.focusdeck.ui.errorText

data class BoardActions(
    val onSettings: () -> Unit,
    val onTab: (String) -> Unit,
    val onCollapse: (String, Boolean) -> Unit,
    val onAuthLost: () -> Unit,
)

@Composable
fun BoardScreen(vm: BoardViewModel, ui: UiPrefs, actions: BoardActions, openItem: Pair<String, String>?) {
    val state by vm.state.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.start() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.stop() }
    LaunchedEffect(vm) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.authLost.collect { actions.onAuthLost() }
        }
    }
    BoardContent(
        state = state,
        ui = ui,
        actions = actions,
        openItem = openItem,
        onRefresh = vm::refreshAll,
        onDone = vm::requestDone,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BoardContent(
    state: BoardState,
    ui: UiPrefs,
    actions: BoardActions,
    openItem: Pair<String, String>?,
    onRefresh: () -> Unit,
    onDone: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sizeClass = currentWindowAdaptiveInfo().windowSizeClass
    val grid = useGrid(sizeClass.minWidthDp.toFloat(), sizeClass.minHeightDp.toFloat())
    val now = remember(state.boxes) { ZonedDateTime.now() }

    var detailBox by rememberSaveable { mutableStateOf<String?>(null) }
    var detailItem by rememberSaveable { mutableStateOf<String?>(null) }
    var handledBox by rememberSaveable { mutableStateOf<String?>(null) }
    var handledItem by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(openItem, state.boxes) {
        val target = openItem ?: return@LaunchedEffect
        if (target.first == handledBox && target.second == handledItem) return@LaunchedEffect
        if (state.boxes[target.first]?.items?.any { it.id == target.second } == true) {
            handledBox = target.first
            handledItem = target.second
            detailBox = target.first
            detailItem = target.second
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
                canMove = false,
                onDone = {
                    onDone(box.id, shown.id)
                    close()
                },
                onMove = {},
            )
        }
    }

    Scaffold(
        modifier = modifier,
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
                Text(
                    stringResource(R.string.board_unreachable, stringResource(errorText(failure))),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            val profile = state.profile
            if (profile == null) {
                Skeletons()
            } else if (grid) {
                GridBoard(profile, state.boxes, now, { b, i -> detailBox = b; detailItem = i.id }, Modifier.weight(1f))
            } else {
                ListBoard(
                    profile, state.boxes, ui, now,
                    refreshing = state.loadingProfile,
                    onRefresh = onRefresh,
                    onTab = actions.onTab,
                    onCollapse = actions.onCollapse,
                    onItem = { b, i -> detailBox = b; detailItem = i.id },
                    modifier = Modifier.weight(1f),
                )
            }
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
