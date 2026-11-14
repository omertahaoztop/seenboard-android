package tr.omertahaoztop.focusdeck.capture

import kotlinx.coroutines.flow.first
import tr.omertahaoztop.focusdeck.api.ApiFailure
import tr.omertahaoztop.focusdeck.api.ApiResult
import tr.omertahaoztop.focusdeck.api.CaptureRequest
import tr.omertahaoztop.focusdeck.api.CaptureResponse
import tr.omertahaoztop.focusdeck.api.ErrorCode
import tr.omertahaoztop.focusdeck.api.FocusdeckApi
import java.time.OffsetDateTime
import java.util.Locale

enum class NoteFate { SENT, KEEP, FAILED, AUTH }

fun fateOf(result: ApiResult<CaptureResponse>): NoteFate = when (result) {
    is ApiResult.Ok -> NoteFate.SENT
    is ApiResult.Err -> when (val f = result.failure) {
        is ApiFailure.Server -> when {
            f.status == 401 || f.code == ErrorCode.UNAUTHORIZED -> NoteFate.AUTH
            f.code == ErrorCode.INVALID || f.code == ErrorCode.KEY_REUSED ||
                f.code == ErrorCode.UNSUPPORTED || f.code == ErrorCode.NOT_FOUND -> NoteFate.FAILED
            else -> NoteFate.KEEP
        }
        is ApiFailure.Network, is ApiFailure.Uncertain -> NoteFate.KEEP
    }
}

sealed interface SendOutcome {
    data class Sent(val response: CaptureResponse) : SendOutcome
    data object Queued : SendOutcome
    data class Rejected(val text: String, val message: String) : SendOutcome
    data object AuthLost : SendOutcome
}

class CaptureSender(
    private val queue: CaptureQueue,
    /** Runs after notes reach the server, since a captured note can carry a reminder. */
    private val onSent: () -> Unit = {},
    private val api: suspend () -> Pair<FocusdeckApi, String>?,
) {
    /** [replacing] names a queued note that the new one supersedes; it is dropped only once the new note is stored. */
    suspend fun submit(text: String, now: OffsetDateTime, lang: String, replacing: String? = null): SendOutcome {
        val note = queue.add(text, now, lang)
        if (replacing != null) queue.remove(replacing)
        val (client, profile) = api() ?: return SendOutcome.Queued
        val result = client.capture(profile, CaptureRequest(note.text, note.at, note.lang), note.id)
        return when (fateOf(result)) {
            NoteFate.SENT -> {
                queue.remove(note.id)
                onSent()
                SendOutcome.Sent((result as ApiResult.Ok).value)
            }
            NoteFate.KEEP -> SendOutcome.Queued
            NoteFate.FAILED -> {
                queue.remove(note.id)
                SendOutcome.Rejected(note.text, serverMessage(result))
            }
            NoteFate.AUTH -> SendOutcome.AuthLost
        }
    }

    suspend fun drain(): Boolean {
        val pending = queue.notes.first().filter { it.failed == null }
        if (pending.isEmpty()) return false
        val (client, profile) = api() ?: return false
        val seen = pending.mapTo(HashSet()) { it.id }
        var retry = false
        var sent = false
        var auth = false
        for (note in pending) {
            val result = client.capture(profile, CaptureRequest(note.text, note.at, note.lang), note.id)
            when (fateOf(result)) {
                NoteFate.SENT -> {
                    queue.remove(note.id)
                    sent = true
                }
                NoteFate.KEEP -> {
                    retry = true
                    if ((result as? ApiResult.Err)?.failure is ApiFailure.Network) break
                }
                NoteFate.FAILED -> queue.markFailed(note.id, serverMessage(result))
                NoteFate.AUTH -> {
                    auth = true
                    break
                }
            }
        }
        if (sent) onSent()
        return !auth && (retry || queue.notes.first().any { it.failed == null && it.id !in seen })
    }

    private fun serverMessage(result: ApiResult<*>): String =
        ((result as? ApiResult.Err)?.failure as? ApiFailure.Server)?.message.orEmpty()
}

fun deviceLang(locale: Locale = Locale.getDefault()): String =
    if (locale.language == "tr") "tr" else "en"
