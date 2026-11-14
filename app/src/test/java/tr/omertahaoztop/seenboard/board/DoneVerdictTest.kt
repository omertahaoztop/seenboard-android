package tr.omertahaoztop.seenboard.board

import org.junit.Test
import org.junit.Assert.assertEquals
import tr.omertahaoztop.seenboard.api.ActionResponse
import tr.omertahaoztop.seenboard.api.ApiFailure
import tr.omertahaoztop.seenboard.api.ApiResult
import tr.omertahaoztop.seenboard.api.ErrorCode
import tr.omertahaoztop.seenboard.api.Item
import tr.omertahaoztop.seenboard.api.ItemsResponse
import tr.omertahaoztop.seenboard.api.NetworkKind

class DoneVerdictTest {
    @Test fun okIsDone() = assertEquals(DoneVerdict.Done, doneVerdict(ApiResult.Ok(ActionResponse())))

    @Test fun serverErrorFails() = assertEquals(
        DoneVerdict.Failed(ApiFailure.Server(502, ErrorCode.PLUGIN, "x")),
        doneVerdict(ApiResult.Err(ApiFailure.Server(502, ErrorCode.PLUGIN, "x"))),
    )

    @Test fun networkFailsBecauseRequestNeverLeft() = assertEquals(
        DoneVerdict.Failed(ApiFailure.Network(NetworkKind.CONNECT, "d")),
        doneVerdict(ApiResult.Err(ApiFailure.Network(NetworkKind.CONNECT, "d"))),
    )

    @Test fun uncertainStaysUncertain() = assertEquals(
        DoneVerdict.Uncertain,
        doneVerdict(ApiResult.Err(ApiFailure.Uncertain("t"))),
    )

    private fun list(vararg ids: String) =
        ApiResult.Ok(ItemsResponse(ids.map { Item(it, it) }, "2026-11-14T00:00:00Z"))

    @Test fun missingItemIsGone() = assertEquals(Afterwards.GONE, resolveUncertain(list("b"), "x"))

    @Test fun presentItemIsStillThere() = assertEquals(Afterwards.STILL_THERE, resolveUncertain(list("x"), "x"))

    @Test fun failedRelistIsUnknown() = assertEquals(
        Afterwards.UNKNOWN,
        resolveUncertain(ApiResult.Err(ApiFailure.Uncertain("t")), "x"),
    )
}
