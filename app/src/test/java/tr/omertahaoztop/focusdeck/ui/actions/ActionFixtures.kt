package tr.omertahaoztop.focusdeck.ui.actions

import android.os.Looper
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.hasText
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit
import org.robolectric.Shadows.shadowOf
import tr.omertahaoztop.focusdeck.api.ActionRequest
import tr.omertahaoztop.focusdeck.api.ActionResponse
import tr.omertahaoztop.focusdeck.api.ApiResult
import tr.omertahaoztop.focusdeck.api.CaptureRequest
import tr.omertahaoztop.focusdeck.api.CaptureResponse
import tr.omertahaoztop.focusdeck.api.Describe
import tr.omertahaoztop.focusdeck.api.DropRequest
import tr.omertahaoztop.focusdeck.api.DropResponse
import tr.omertahaoztop.focusdeck.api.FocusdeckApi
import tr.omertahaoztop.focusdeck.api.Item
import tr.omertahaoztop.focusdeck.api.ItemsResponse
import tr.omertahaoztop.focusdeck.api.ProfileView
import tr.omertahaoztop.focusdeck.api.ProfilesResponse
import tr.omertahaoztop.focusdeck.api.BoxView
import tr.omertahaoztop.focusdeck.api.ErrorCode
import tr.omertahaoztop.focusdeck.api.ApiFailure

val DONE_ONLY = Describe(listOf("done"), true, false)
val DONE_REORDER = Describe(listOf("done", "reorder"), true, false)
val NO_DONE = Describe(emptyList(), true, false)
val NO_DROP = Describe(listOf("done"), false, false)

fun testBox(id: String, title: String, describe: Describe?, row: Int = 0) =
    BoxView(id, title, "p-$id", row, 0, 1, 1, 3600, describe)

class FakeApi(boxes: List<BoxView>, items: Map<String, List<Item>>) : FocusdeckApi {
    private val profileView = ProfileView("main", null, boxes)
    private val lists = items.mapValues { it.value.toMutableList() }
    val actions = mutableListOf<Pair<String, ActionRequest>>()
    val drops = mutableListOf<Pair<String, DropRequest>>()
    var captureResult: ApiResult<CaptureResponse> =
        ApiResult.Err(ApiFailure.Server(400, ErrorCode.INVALID, "unset"))

    var profilesResult: ApiResult<ProfilesResponse> = ApiResult.Ok(ProfilesResponse(listOf("main")))

    override suspend fun profiles() = profilesResult
    override suspend fun profile(p: String) = ApiResult.Ok(profileView)
    override suspend fun items(p: String, box: String): ApiResult<ItemsResponse> =
        ApiResult.Ok(ItemsResponse(lists[box].orEmpty().toList(), "t"))

    override suspend fun action(p: String, box: String, req: ActionRequest): ApiResult<ActionResponse> {
        actions += box to req
        if (req.action == "done") lists[box]?.removeAll { it.id == req.item }
        return ApiResult.Ok(ActionResponse())
    }

    override suspend fun drop(p: String, box: String, req: DropRequest, key: String): ApiResult<DropResponse> {
        drops += box to req
        return ApiResult.Ok(DropResponse(req.item))
    }

    override suspend fun capture(p: String, req: CaptureRequest, key: String) = captureResult
    override suspend fun reminders(p: String, since: OffsetDateTime) = error("unused")
}

fun idleMain(seconds: Long) {
    shadowOf(Looper.getMainLooper()).idleFor(seconds, TimeUnit.SECONDS)
}

fun ComposeTestRule.waitForText(text: String) {
    waitUntil(5_000) { onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
}
