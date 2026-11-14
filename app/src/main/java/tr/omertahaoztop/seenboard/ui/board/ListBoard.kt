package tr.omertahaoztop.seenboard.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.ZonedDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tr.omertahaoztop.seenboard.ui.actions.ActionableRow
import tr.omertahaoztop.seenboard.ui.actions.DragState
import tr.omertahaoztop.seenboard.ui.actions.DropMarkers
import tr.omertahaoztop.seenboard.ui.actions.ItemActions
import tr.omertahaoztop.seenboard.ui.actions.dropFrame
import tr.omertahaoztop.seenboard.ui.actions.headerDropTarget
import tr.omertahaoztop.seenboard.R
import tr.omertahaoztop.seenboard.api.Item
import tr.omertahaoztop.seenboard.api.ProfileView
import tr.omertahaoztop.seenboard.board.BoxState
import tr.omertahaoztop.seenboard.board.ListRow
import tr.omertahaoztop.seenboard.board.Section
import tr.omertahaoztop.seenboard.board.Tab as BoardTab
import tr.omertahaoztop.seenboard.board.TITLE_SEPARATOR
import tr.omertahaoztop.seenboard.board.groupTabs
import tr.omertahaoztop.seenboard.board.listRows
import tr.omertahaoztop.seenboard.board.splitEmptyRuns
import tr.omertahaoztop.seenboard.ui.failureText
import tr.omertahaoztop.seenboard.settings.UiPrefs

private const val HOVER_OPEN_MILLIS = 600L

private fun BoxState.visible(): List<Item> = items.filter { it.id !in hidden }

internal fun BoxState.visibleCount(): Int = items.count { it.id !in hidden }

internal fun BoxState.overdueCount(): Int = items.count { it.id !in hidden && it.overdue }

private fun tabKey(tab: BoardTab): String = tab.group ?: ""

@Composable
internal fun ListBoard(
    profile: ProfileView,
    boxes: Map<String, BoxState>,
    ui: UiPrefs,
    now: ZonedDateTime,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onTab: (String) -> Unit,
    onCollapse: (String, Boolean) -> Unit,
    onItem: (String, Item) -> Unit,
    modifier: Modifier = Modifier,
    itemActions: ItemActions? = null,
) {
    val tabs = remember(profile) { groupTabs(profile.boxes).sortedBy { it.group == null } }
    if (tabs.isEmpty()) return
    val saved = tabs.indexOfFirst { tabKey(it) == ui.selectedTab }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = saved) { tabs.size }
    val scope = rememberCoroutineScope()

    LaunchedEffect(saved) {
        if (pager.currentPage != saved) pager.scrollToPage(saved)
    }
    LaunchedEffect(pager.settledPage) {
        if (pager.settledPage != saved && pager.settledPage < tabs.size) onTab(tabKey(tabs[pager.settledPage]))
    }

    Column(modifier) {
        if (tabs.size > 1) {
            PrimaryScrollableTabRow(selectedTabIndex = pager.currentPage.coerceAtMost(tabs.size - 1), edgePadding = 8.dp) {
                tabs.forEachIndexed { index, tab ->
                    val states = tab.sections.mapNotNull { boxes[it.box.id] }
                    val label = tab.group ?: stringResource(R.string.tab_other)
                    Tab(
                        selected = pager.currentPage == index,
                        onClick = { scope.launch { pager.animateScrollToPage(index) } },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("$label ${states.sumOf { it.visibleCount() }}")
                                if (states.any { it.overdueCount() > 0 }) {
                                    Box(
                                        Modifier.padding(start = 6.dp).size(8.dp).testTag("overdue-dot")
                                            .background(MaterialTheme.colorScheme.error, CircleShape),
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { tabs[it].group ?: "" }) { page ->
            TabPage(tabs[page], boxes, ui, now, refreshing, onRefresh, onCollapse, onItem, itemActions)
        }
    }
}

@Composable
private fun TabPage(
    tab: BoardTab,
    boxes: Map<String, BoxState>,
    ui: UiPrefs,
    now: ZonedDateTime,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onCollapse: (String, Boolean) -> Unit,
    onItem: (String, Item) -> Unit,
    itemActions: ItemActions?,
) {
    val counts = tab.sections.associate { s ->
        val state = boxes[s.box.id]
        s.box.id to if (s.box.describe == null) 1 else state?.visibleCount() ?: 0
    }
    val merged = listRows(tab.sections, counts, ui.collapsed)
    val rows = if (itemActions?.drag?.active != null) merged.splitEmptyRuns() else merged
    val hover = itemActions?.drag?.hoverBox
    LaunchedEffect(hover) {
        val target = rows.filterIsInstance<ListRow.Box>().firstOrNull { it.section.box.id == hover }
        if (target != null && target.collapsed) {
            delay(HOVER_OPEN_MILLIS)
            onCollapse(target.section.box.id, false)
        }
    }
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState()) {
            for (row in rows) {
                when (row) {
                    is ListRow.EmptyRun -> item(key = "run:${row.sections.first().box.id}") {
                        val text = row.sections.joinToString(TITLE_SEPARATOR) { it.name } + " 0"
                        Text(
                            text,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { row.sections.forEach { onCollapse(it.box.id, false) } }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    is ListRow.Box -> section(row, boxes[row.section.box.id], now, onCollapse, onItem, itemActions)
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(
    row: ListRow.Box,
    state: BoxState?,
    now: ZonedDateTime,
    onCollapse: (String, Boolean) -> Unit,
    onItem: (String, Item) -> Unit,
    itemActions: ItemActions?,
) {
    val id = row.section.box.id
    item(key = "h:$id") {
        SectionHeader(row.section, state, row.collapsed, itemActions?.drag) { onCollapse(id, !row.collapsed) }
    }
    if (row.collapsed || state == null) return
    val faded = if (state.stale) Modifier.alpha(0.5f) else Modifier
    items(state.visible(), key = { "i:$id:${it.id}" }) { item ->
        if (itemActions == null) {
            ItemRow(item, now, faded.clickable { onItem(id, item) })
        } else {
            ActionableRow(state, item, itemActions, onClick = { onItem(id, item) }, modifier = if (itemActions.drag.dimmed(state.box)) Modifier.alpha(0.4f) else Modifier) {
                ItemRow(item, now, faded)
            }
        }
    }
    if (state.error != null || state.failure != null) item(key = "e:$id") { ErrorLine(state) }
}

@Composable
private fun SectionHeader(section: Section, state: BoxState?, collapsed: Boolean, drag: DragState?, onToggle: () -> Unit) {
    val dragModifier = if (drag == null) Modifier else Modifier.headerDropTarget(drag, section.box.id).dropFrame(drag, section.box)
    Row(
        Modifier.fillMaxWidth().then(dragModifier).testTag("section-${section.box.id}").clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(if (collapsed) "▸" else "▾", Modifier.clearAndSetSemantics {})
        Text(section.name, style = MaterialTheme.typography.titleMedium)
        Counts(state?.visibleCount() ?: 0, state?.overdueCount() ?: 0)
        if (drag != null) DropMarkers(drag, section.box)
    }
}

@Composable
internal fun Counts(count: Int, overdue: Int) {
    Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (overdue > 0) Text("$overdue!", color = MaterialTheme.colorScheme.error)
}

@Composable
internal fun ErrorLine(state: BoxState, modifier: Modifier = Modifier) {
    val text = state.error ?: state.failure?.let { failureText(it) } ?: return
    Text(
        text,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
}
