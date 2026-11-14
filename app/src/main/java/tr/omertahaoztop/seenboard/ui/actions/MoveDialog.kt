package tr.omertahaoztop.seenboard.ui.actions

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tr.omertahaoztop.seenboard.R
import tr.omertahaoztop.seenboard.api.BoxView
import tr.omertahaoztop.seenboard.board.groupTabs

private fun targets(boxes: List<BoxView>, fromBoxId: String): List<BoxView> =
    boxes.filter { it.id != fromBoxId && it.describe?.acceptsDrop == true }

fun canMoveFrom(boxes: List<BoxView>, fromBoxId: String): Boolean = targets(boxes, fromBoxId).isNotEmpty()

@Composable
fun MoveDialog(boxes: List<BoxView>, fromBoxId: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val tabs = groupTabs(targets(boxes, fromBoxId)).sortedBy { it.group == null }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_title)) },
        text = {
            LazyColumn {
                tabs.forEach { tab ->
                    item(key = "g:${tab.group}") {
                        Text(
                            tab.group ?: stringResource(R.string.tab_other),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(tab.sections, key = { "b:${it.box.id}" }) { section ->
                        TextButton(onClick = { onPick(section.box.id) }, Modifier.fillMaxWidth()) {
                            Text(section.name, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
