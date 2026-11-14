package tr.omertahaoztop.focusdeck.board

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import tr.omertahaoztop.focusdeck.api.ActionRequest
import tr.omertahaoztop.focusdeck.api.ApiFailure
import tr.omertahaoztop.focusdeck.api.ApiResult
import tr.omertahaoztop.focusdeck.api.BoxView
import tr.omertahaoztop.focusdeck.api.DropRequest
import tr.omertahaoztop.focusdeck.api.ErrorCode
import tr.omertahaoztop.focusdeck.api.FocusdeckApi
import tr.omertahaoztop.focusdeck.api.Item
import tr.omertahaoztop.focusdeck.api.ItemsResponse
import tr.omertahaoztop.focusdeck.api.ProfileView
import tr.omertahaoztop.focusdeck.api.Source

const val UNDO_MILLIS = 5_000L
const val MIN_REFRESH_SECONDS = 5L
const val PROFILE_RETRY_MILLIS = 10_000L
private const val MAX_REFRESH_SECONDS = 86_400L

data class BoxState(
    val box: BoxView,
    val items: List<Item> = emptyList(),
    val error: String? = null,
    val failure: ApiFailure? = null,
    val stale: Boolean = false,
    val loading: Boolean = false,
    val hidden: Set<String> = emptySet(),
)

data class PendingDone(val boxId: String, val item: Item, val deadlineMillis: Long)

sealed interface BoardMessage {
    data class Done(val title: String) : BoardMessage
    data class DoneFailed(val title: String, val failure: ApiFailure) : BoardMessage
    data class DoneUncertain(val title: String) : BoardMessage
    data class DoneUnconfirmed(val title: String) : BoardMessage
    data class DropRejected(val boxTitle: String) : BoardMessage
    data class ActionFailed(val failure: ApiFailure, val retry: (() -> Unit)?) : BoardMessage
}

data class BoardState(
    val profile: ProfileView? = null,
    val boxes: Map<String, BoxState> = emptyMap(),
    val loadingProfile: Boolean = false,
    val unreachable: ApiFailure? = null,
    val pendingDone: PendingDone? = null,
    val message: BoardMessage? = null,
)

class BoardViewModel(
    api: FocusdeckApi,
    profile: String,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private class Binding(val api: FocusdeckApi, val profile: String)

    private var binding = Binding(api, profile)
    private val _state = MutableStateFlow(BoardState())
    val state: StateFlow<BoardState> = _state.asStateFlow()

    private val _authLost = MutableSharedFlow<Unit>(replay = 1)
    val authLost: SharedFlow<Unit> = _authLost.asSharedFlow()

    private var authLostEmitted = false
    private var polling = false
    private var profileJob: Job? = null
    private var undoTimer: Job? = null
    private val pollJobs = mutableMapOf<String, Job>()
    private val issued = mutableMapOf<String, Long>()
    private val applied = mutableMapOf<String, Long>()

    /** Work still running for the previous connection finishes without touching the new board. */
    fun bind(api: FocusdeckApi, profile: String) {
        if (binding.api === api && binding.profile == profile) return
        flushPending()
        cancelPolling()
        binding = Binding(api, profile)
        issued.clear()
        applied.clear()
        authLostEmitted = false
        _authLost.resetReplayCache()
        _state.value = BoardState()
        if (polling) keepLoadingProfile(binding, waitFirst = false)
    }

    fun start() {
        authLostEmitted = false
        _authLost.resetReplayCache()
        polling = true
        cancelPolling()
        keepLoadingProfile(binding, waitFirst = false)
    }

    fun stop(flush: Boolean = true) {
        polling = false
        cancelPolling()
        _state.update { s -> s.copy(loadingProfile = false, boxes = s.boxes.mapValues { it.value.copy(loading = false) }) }
        if (flush) flushPending()
    }

    fun refreshAll() {
        val b = binding
        viewModelScope.launch {
            val started = loadProfile(b)
            if (b !== binding) return@launch
            if (started == null && polling && profileJob?.isActive != true) keepLoadingProfile(b, waitFirst = true)
            _state.value.boxes.values
                .filter { it.box.describe != null && it.box.id !in started.orEmpty() }
                .forEach { launch { refreshBoxNow(b, it.box.id) } }
        }
    }

    fun refreshBox(boxId: String) {
        val b = binding
        viewModelScope.launch { refreshBoxNow(b, boxId) }
    }

    fun requestDone(boxId: String, itemId: String) {
        val box = _state.value.boxes[boxId] ?: return
        if (itemId in box.hidden) return
        val item = box.items.firstOrNull { it.id == itemId } ?: return
        flushPending()
        val pending = PendingDone(boxId, item, clock() + UNDO_MILLIS)
        _state.update { s ->
            s.copy(pendingDone = pending, boxes = s.boxes.updated(boxId) { it.copy(hidden = it.hidden + itemId) })
        }
        undoTimer = viewModelScope.launch {
            delay(UNDO_MILLIS)
            flushPending()
        }
    }

    fun undoDone() {
        val pending = _state.value.pendingDone ?: return
        undoTimer?.cancel()
        undoTimer = null
        _state.update { s ->
            s.copy(pendingDone = null, boxes = s.boxes.updated(pending.boxId) { it.copy(hidden = it.hidden - pending.item.id) })
        }
    }

    fun reorder(boxId: String, itemId: String, position: Int) {
        if (itemId in (_state.value.boxes[boxId]?.hidden ?: return)) return
        val b = binding
        viewModelScope.launch {
            val req = ActionRequest(itemId, "reorder", buildJsonObject { put("position", position) })
            val result = b.api.action(b.profile, boxId, req)
            if (b !== binding) return@launch
            noteAuth(result)
            if (result is ApiResult.Err) {
                postMessage(BoardMessage.ActionFailed(result.failure, null))
            }
            refreshBoxNow(b, boxId)
        }
    }

    fun drop(fromBoxId: String, itemId: String, toBoxId: String) {
        val boxes = _state.value.boxes
        val from = boxes[fromBoxId] ?: return
        val to = boxes[toBoxId] ?: return
        if (to.box.describe?.acceptsDrop != true) {
            postMessage(BoardMessage.DropRejected(to.box.title))
            return
        }
        if (itemId in from.hidden) return
        val item = from.items.firstOrNull { it.id == itemId } ?: return
        val request = DropRequest(item = item, from = Source(from.box.plugin, itemId))
        val key = UUID.randomUUID().toString()
        val b = binding
        viewModelScope.launch { sendDrop(b, fromBoxId, toBoxId, request, key) }
    }

    fun messageShown(shown: BoardMessage) {
        _state.update { if (it.message == shown) it.copy(message = null) else it }
    }

    override fun onCleared() {
        flushPending()
    }

    private suspend fun sendDrop(b: Binding, fromBoxId: String, toBoxId: String, request: DropRequest, key: String) {
        val result = b.api.drop(b.profile, toBoxId, request, key)
        if (b !== binding) return
        noteAuth(result)
        when (result) {
            is ApiResult.Ok -> {
                refreshBoxNow(b, fromBoxId) ?: return
                refreshBoxNow(b, toBoxId)
            }
            is ApiResult.Err -> {
                val failure = result.failure
                val retryable = failure !is ApiFailure.Server || failure.code == ErrorCode.IN_PROGRESS
                val retry: (() -> Unit)? = if (retryable) {
                    { viewModelScope.launch { sendDrop(b, fromBoxId, toBoxId, request, key) } }
                } else {
                    null
                }
                postMessage(BoardMessage.ActionFailed(failure, retry))
            }
        }
    }

    private fun flushPending() {
        val pending = _state.value.pendingDone ?: return
        undoTimer?.cancel()
        undoTimer = null
        _state.update { it.copy(pendingDone = null) }
        val b = binding
        // viewModelScope is already cancelled when onCleared calls this, so the send must not be its child
        viewModelScope.launch(NonCancellable) { sendDone(b, pending) }
    }

    private suspend fun sendDone(b: Binding, pending: PendingDone) {
        val result = b.api.action(b.profile, pending.boxId, ActionRequest(pending.item.id, "done"))
        if (b !== binding) return
        noteAuth(result)
        val title = pending.item.title
        val id = pending.item.id
        when (val verdict = doneVerdict(result)) {
            DoneVerdict.Done -> finishDone(b, pending)
            is DoneVerdict.Failed -> {
                unhide(pending)
                postMessage(BoardMessage.DoneFailed(title, verdict.failure))
            }
            DoneVerdict.Uncertain -> {
                val relist = refreshBoxNow(b, pending.boxId) ?: return
                when (resolveUncertain(relist, id)) {
                    Afterwards.GONE -> finishDone(b, pending, relistOwnBox = false)
                    Afterwards.STILL_THERE -> {
                        unhide(pending)
                        postMessage(BoardMessage.DoneUncertain(title))
                    }
                    Afterwards.UNKNOWN -> {
                        unhide(pending)
                        postMessage(BoardMessage.DoneUnconfirmed(title))
                    }
                }
            }
        }
    }

    private suspend fun finishDone(b: Binding, pending: PendingDone, relistOwnBox: Boolean = true) {
        val plugin = _state.value.boxes[pending.boxId]?.box?.plugin
        _state.update { s ->
            s.copy(boxes = s.boxes.updated(pending.boxId) {
                it.copy(items = it.items.filterNot { i -> i.id == pending.item.id }, hidden = it.hidden - pending.item.id)
            })
        }
        postMessage(BoardMessage.Done(pending.item.title))
        if (plugin == null) return
        _state.value.boxes.values
            .filter { it.box.plugin == plugin && it.box.describe != null }
            .filter { if (it.box.id == pending.boxId) relistOwnBox else polling }
            .forEach { refreshBoxNow(b, it.box.id) ?: return }
    }

    private fun unhide(pending: PendingDone) {
        _state.update { s -> s.copy(boxes = s.boxes.updated(pending.boxId) { it.copy(hidden = it.hidden - pending.item.id) }) }
    }

    private fun keepLoadingProfile(b: Binding, waitFirst: Boolean) {
        profileJob = viewModelScope.launch {
            if (waitFirst) delay(PROFILE_RETRY_MILLIS)
            while (polling && b === binding && loadProfile(b) == null) {
                startPolls(b)
                delay(PROFILE_RETRY_MILLIS)
            }
        }
    }

    /** Null when the profile could not be fetched; otherwise ids of boxes whose polling was newly started. */
    private suspend fun loadProfile(b: Binding): Set<String>? {
        if (b !== binding) return emptySet()
        _state.update { it.copy(loadingProfile = true) }
        val result = b.api.profile(b.profile)
        if (b !== binding) return emptySet()
        noteAuth(result)
        when (result) {
            is ApiResult.Err -> {
                _state.update { it.copy(loadingProfile = false, unreachable = result.failure) }
                return null
            }
            is ApiResult.Ok -> {
                val view = result.value
                val ids = view.boxes.map { it.id }.toSet()
                _state.update { s ->
                    s.copy(
                        profile = view,
                        loadingProfile = false,
                        unreachable = null,
                        boxes = view.boxes.associate { box ->
                            val old = s.boxes[box.id]
                            val fresh = old?.copy(box = box, error = box.error, failure = old.failure.takeIf { box.describe != null })
                            box.id to (fresh ?: BoxState(box = box, error = box.error))
                        },
                    )
                }
                pollJobs.keys.filter { it !in ids }.forEach { pollJobs.remove(it)?.cancel() }
                return startPolls(b)
            }
        }
    }

    /** Polls the last known boxes; returns ids of boxes whose polling was newly started. */
    private fun startPolls(b: Binding): Set<String> {
        if (!polling || b !== binding) return emptySet()
        val started = mutableSetOf<String>()
        for (box in _state.value.profile?.boxes.orEmpty()) {
            if (box.describe == null) {
                pollJobs.remove(box.id)?.cancel()
                continue
            }
            if (pollJobs[box.id]?.isActive == true) continue
            pollJobs[box.id] = viewModelScope.launch {
                while (true) {
                    refreshBoxNow(b, box.id)
                    delay(currentRefresh(box.id).coerceIn(MIN_REFRESH_SECONDS, MAX_REFRESH_SECONDS) * 1000)
                }
            }
            started += box.id
        }
        return started
    }

    private fun currentRefresh(boxId: String): Long = _state.value.boxes[boxId]?.box?.refresh ?: 0L

    private fun cancelPolling() {
        profileJob?.cancel()
        profileJob = null
        pollJobs.values.forEach { it.cancel() }
        pollJobs.clear()
    }

    /** Null when the connection changed before the list could be applied. */
    private suspend fun refreshBoxNow(b: Binding, boxId: String): ApiResult<ItemsResponse>? {
        if (b !== binding) return null
        _state.update { s -> s.copy(boxes = s.boxes.updated(boxId) { it.copy(loading = true) }) }
        val generation = (issued[boxId] ?: 0L) + 1
        issued[boxId] = generation
        val result = b.api.items(b.profile, boxId)
        if (b !== binding) return null
        noteAuth(result)
        if (generation < (applied[boxId] ?: 0L)) return result
        applied[boxId] = generation
        _state.update { s ->
            s.copy(boxes = s.boxes.updated(boxId) {
                when (result) {
                    is ApiResult.Ok -> it.copy(items = result.value.items.distinctBy { i -> i.id }, failure = null, stale = false, loading = false)
                    is ApiResult.Err -> it.copy(failure = result.failure, stale = true, loading = false)
                }
            })
        }
        return result
    }

    private fun noteAuth(result: ApiResult<*>) {
        val failure = (result as? ApiResult.Err)?.failure as? ApiFailure.Server ?: return
        if (failure.status != 401) return
        polling = false
        cancelPolling()
        if (authLostEmitted) return
        authLostEmitted = true
        _authLost.tryEmit(Unit)
    }

    private fun postMessage(message: BoardMessage) {
        _state.update { it.copy(message = message) }
    }
}

private fun Map<String, BoxState>.updated(boxId: String, change: (BoxState) -> BoxState): Map<String, BoxState> {
    val current = this[boxId] ?: return this
    return this + (boxId to change(current))
}
