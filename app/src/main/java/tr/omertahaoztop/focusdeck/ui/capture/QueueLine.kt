package tr.omertahaoztop.focusdeck.ui.capture

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tr.omertahaoztop.focusdeck.R
import tr.omertahaoztop.focusdeck.capture.QueuedNote

@Composable
fun QueueLine(notes: List<QueuedNote>, onFailedClick: () -> Unit, modifier: Modifier = Modifier) {
    val failed = notes.count { it.failed != null }
    val waiting = notes.size - failed
    if (waiting == 0 && failed == 0) return
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        if (waiting > 0) {
            Text(
                pluralStringResource(R.plurals.queue_waiting, waiting, waiting),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (failed > 0) {
            Text(
                pluralStringResource(R.plurals.queue_failed, failed, failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.clickable(onClick = onFailedClick),
            )
        }
    }
}

@Composable
fun FailedNotesDialog(
    notes: List<QueuedNote>,
    onEdit: (QueuedNote) -> Unit,
    onDelete: (QueuedNote) -> Unit,
    onDismiss: () -> Unit,
) {
    val failed = notes.filter { it.failed != null }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.failed_notes_title)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(failed, key = { it.id }) { note ->
                    Column {
                        Text(note.text, style = MaterialTheme.typography.bodyMedium)
                        Text(note.failed.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        Row {
                            TextButton(onClick = { onEdit(note) }) { Text(stringResource(R.string.note_edit)) }
                            TextButton(onClick = { onDelete(note) }) { Text(stringResource(R.string.note_delete)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}
