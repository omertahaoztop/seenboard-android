package tr.omertahaoztop.seenboard.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import tr.omertahaoztop.seenboard.AppGraph
import tr.omertahaoztop.seenboard.api.SeenboardApi
import tr.omertahaoztop.seenboard.board.BoardViewModel
import tr.omertahaoztop.seenboard.capture.enqueueCaptureDrain
import tr.omertahaoztop.seenboard.ui.capture.CaptureHandle
import tr.omertahaoztop.seenboard.settings.UiPrefs
import tr.omertahaoztop.seenboard.ui.board.BoardActions
import tr.omertahaoztop.seenboard.ui.board.BoardScreen

private sealed interface Connection {
    data object Loading : Connection
    data object Missing : Connection
    data class Ready(val api: SeenboardApi, val profile: String) : Connection
}

@Composable
fun BoardHost(
    graph: AppGraph,
    openItem: Pair<String, String>?,
    onOpenItemHandled: () -> Unit,
    onSettings: () -> Unit,
    onAuthLost: () -> Unit,
) {
    val connection by produceState<Connection>(Connection.Loading, graph) {
        value = graph.api()?.let { (api, profile) -> Connection.Ready(api, profile) } ?: Connection.Missing
    }
    val ui by graph.settings.ui.collectAsState(UiPrefs(null, emptyMap(), false))
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val capture = remember(graph) {
        CaptureHandle(graph.captureSender, graph.captureQueue) { enqueueCaptureDrain(context) }
    }

    when (val c = connection) {
        Connection.Loading -> Unit
        Connection.Missing -> LaunchedEffect(Unit) { onAuthLost() }
        is Connection.Ready -> {
            val vm = viewModel<BoardViewModel> { BoardViewModel(c.api, c.profile) }
            // Declared before BoardScreen so the new connection is bound before its ON_START starts polling.
            DisposableEffect(vm, c) {
                vm.bind(c.api, c.profile)
                onDispose {}
            }
            BoardScreen(
                vm = vm,
                ui = ui,
                actions = BoardActions(
                    onSettings = onSettings,
                    onTab = { scope.launch { graph.settings.setSelectedTab(it) } },
                    onCollapse = { id, collapsed -> scope.launch { graph.settings.setCollapsed(id, collapsed) } },
                    onAuthLost = onAuthLost,
                ),
                openItem = openItem,
                onOpenItemHandled = onOpenItemHandled,
                capture = capture,
            )
        }
    }
}
