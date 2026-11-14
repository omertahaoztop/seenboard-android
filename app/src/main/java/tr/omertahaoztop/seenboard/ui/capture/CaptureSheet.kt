package tr.omertahaoztop.seenboard.ui.capture

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import java.time.OffsetDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import tr.omertahaoztop.seenboard.R
import tr.omertahaoztop.seenboard.api.CaptureResponse
import tr.omertahaoztop.seenboard.capture.CaptureQueue
import tr.omertahaoztop.seenboard.capture.CaptureSender
import tr.omertahaoztop.seenboard.capture.QueuedNote
import tr.omertahaoztop.seenboard.capture.SendOutcome
import tr.omertahaoztop.seenboard.capture.deviceLang

class CaptureHandle(val sender: CaptureSender, val queue: CaptureQueue, val drain: () -> Unit)

@Stable
class CaptureUiState(
    private val handle: CaptureHandle,
    private val scope: CoroutineScope,
    private val onSent: (CaptureResponse) -> Unit,
    private val onQueued: () -> Unit,
    private val onAuthLost: () -> Unit,
    private val rejectedFallback: String,
    private val draftKept: String,
    draft: MutableState<String>,
    sheet: MutableState<Boolean>,
    failedList: MutableState<Boolean>,
    replacingId: MutableState<String?>,
) {
    var sheetOpen by sheet
    var failedOpen by failedList
    var text by draft
        private set
    private var replacing by replacingId
    var error by mutableStateOf<String?>(null)
    var sending by mutableStateOf(false)
    var notes by mutableStateOf<List<QueuedNote>>(emptyList())

    fun open() {
        error = null
        sheetOpen = true
    }

    fun type(value: String) {
        text = value
        if (value.isBlank()) replacing = null
    }

    fun submit() {
        val note = text.trim()
        if (note.isEmpty() || sending) return
        sending = true
        error = null
        val replaces = replacing
        scope.launch {
            val outcome = try {
                handle.sender.submit(note, OffsetDateTime.now(), deviceLang(), replaces)
            } finally {
                sending = false
            }
            if (replacing == replaces) replacing = null
            when (outcome) {
                is SendOutcome.Sent -> {
                    text = ""
                    sheetOpen = false
                    onSent(outcome.response)
                }
                SendOutcome.Queued -> {
                    text = ""
                    sheetOpen = false
                    handle.drain()
                    onQueued()
                }
                is SendOutcome.Rejected -> {
                    text = outcome.text
                    error = outcome.message.ifBlank { rejectedFallback }
                }
                SendOutcome.AuthLost -> {
                    sheetOpen = false
                    onAuthLost()
                }
            }
        }
    }

    fun edit(note: QueuedNote) {
        failedOpen = false
        val draft = text.trim()
        if (draft.isNotEmpty() && draft != note.text.trim()) {
            open()
            error = draftKept
            return
        }
        text = note.text
        replacing = note.id
        open()
    }

    fun delete(note: QueuedNote) {
        scope.launch { handle.queue.remove(note.id) }
    }
}

@Composable
fun rememberCaptureUiState(
    handle: CaptureHandle,
    onSent: (CaptureResponse) -> Unit,
    onQueued: () -> Unit,
    onAuthLost: () -> Unit,
): CaptureUiState {
    val scope = rememberCoroutineScope()
    val fallback = stringResource(R.string.capture_rejected)
    val draftKept = stringResource(R.string.capture_draft_kept)
    val sent by rememberUpdatedState(onSent)
    val queued by rememberUpdatedState(onQueued)
    val lost by rememberUpdatedState(onAuthLost)
    val draft = rememberSaveable { mutableStateOf("") }
    val sheet = rememberSaveable { mutableStateOf(false) }
    val failedList = rememberSaveable { mutableStateOf(false) }
    val replacing = rememberSaveable { mutableStateOf<String?>(null) }
    val state = remember(handle) {
        CaptureUiState(handle, scope, { sent(it) }, { queued() }, { lost() }, fallback, draftKept, draft, sheet, failedList, replacing)
    }
    LaunchedEffect(handle) { handle.queue.notes.collect { state.notes = it } }
    return state
}

@Composable
fun CaptureFab(onClick: () -> Unit) {
    val label = stringResource(R.string.capture_fab)
    FloatingActionButton(onClick = onClick, Modifier.semantics { contentDescription = label }) { Text("+") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureSheet(state: CaptureUiState) {
    val focus = remember { FocusRequester() }
    ModalBottomSheet(
        onDismissRequest = { state.sheetOpen = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        LaunchedEffect(Unit) { focus.requestFocus() }
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 24.dp, vertical = 8.dp)) {
            Row {
                OutlinedTextField(
                    value = state.text,
                    onValueChange = state::type,
                    modifier = Modifier.weight(1f).focusRequester(focus).testTag("capture-field"),
                    label = { Text(stringResource(R.string.capture_label)) },
                    singleLine = true,
                    isError = state.error != null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { state.submit() }),
                )
            }
            val error = state.error
            Text(
                error ?: stringResource(R.string.capture_hint),
                style = MaterialTheme.typography.bodySmall,
                color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (error != null) {
                Text(
                    stringResource(R.string.capture_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = state::submit,
                enabled = state.text.isNotBlank() && !state.sending,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
            ) { Text(stringResource(R.string.capture_send)) }
        }
    }
}
