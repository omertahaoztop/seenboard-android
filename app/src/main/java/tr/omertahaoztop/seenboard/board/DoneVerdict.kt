package tr.omertahaoztop.seenboard.board

import tr.omertahaoztop.seenboard.api.ActionResponse
import tr.omertahaoztop.seenboard.api.ApiFailure
import tr.omertahaoztop.seenboard.api.ApiResult
import tr.omertahaoztop.seenboard.api.ItemsResponse

sealed interface DoneVerdict {
    data object Done : DoneVerdict
    data class Failed(val failure: ApiFailure) : DoneVerdict
    data object Uncertain : DoneVerdict
}

fun doneVerdict(result: ApiResult<ActionResponse>): DoneVerdict = when (result) {
    is ApiResult.Ok -> DoneVerdict.Done
    is ApiResult.Err -> if (result.failure is ApiFailure.Uncertain) DoneVerdict.Uncertain else DoneVerdict.Failed(result.failure)
}

enum class Afterwards { GONE, STILL_THERE, UNKNOWN }

fun resolveUncertain(relist: ApiResult<ItemsResponse>, itemId: String): Afterwards = when (relist) {
    is ApiResult.Ok -> if (relist.value.items.any { it.id == itemId }) Afterwards.STILL_THERE else Afterwards.GONE
    is ApiResult.Err -> Afterwards.UNKNOWN
}
