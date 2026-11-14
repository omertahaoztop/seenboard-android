package tr.omertahaoztop.focusdeck.board

import tr.omertahaoztop.focusdeck.api.ActionResponse
import tr.omertahaoztop.focusdeck.api.ApiFailure
import tr.omertahaoztop.focusdeck.api.ApiResult
import tr.omertahaoztop.focusdeck.api.ItemsResponse

sealed interface DoneVerdict {
    data object Done : DoneVerdict
    data class Failed(val message: String) : DoneVerdict
    data object Uncertain : DoneVerdict
}

fun doneVerdict(result: ApiResult<ActionResponse>): DoneVerdict = when (result) {
    is ApiResult.Ok -> DoneVerdict.Done
    is ApiResult.Err -> when (val f = result.failure) {
        is ApiFailure.Server -> DoneVerdict.Failed(f.message)
        is ApiFailure.Network -> DoneVerdict.Failed(f.detail)
        is ApiFailure.Uncertain -> DoneVerdict.Uncertain
    }
}

enum class Afterwards { GONE, STILL_THERE, UNKNOWN }

fun resolveUncertain(relist: ApiResult<ItemsResponse>, itemId: String): Afterwards = when (relist) {
    is ApiResult.Ok -> if (relist.value.items.any { it.id == itemId }) Afterwards.STILL_THERE else Afterwards.GONE
    is ApiResult.Err -> Afterwards.UNKNOWN
}
