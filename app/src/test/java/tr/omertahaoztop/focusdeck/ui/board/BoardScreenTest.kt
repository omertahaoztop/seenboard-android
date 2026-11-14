package tr.omertahaoztop.focusdeck.ui.board

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import java.time.OffsetDateTime
import androidx.lifecycle.viewmodel.compose.viewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tr.omertahaoztop.focusdeck.api.ActionRequest
import tr.omertahaoztop.focusdeck.api.ActionResponse
import tr.omertahaoztop.focusdeck.api.ApiFailure
import tr.omertahaoztop.focusdeck.api.ApiResult
import tr.omertahaoztop.focusdeck.api.CaptureRequest
import tr.omertahaoztop.focusdeck.api.DropRequest
import tr.omertahaoztop.focusdeck.api.DropResponse
import tr.omertahaoztop.focusdeck.api.FocusdeckApi
import tr.omertahaoztop.focusdeck.api.ItemsResponse
import tr.omertahaoztop.focusdeck.api.ProfileView
import tr.omertahaoztop.focusdeck.board.BoardViewModel
import tr.omertahaoztop.focusdeck.ui.actions.idleMain

private class ScriptedApi(val profile: ApiResult<ProfileView>, val items: List<tr.omertahaoztop.focusdeck.api.Item> = emptyList()) :
    FocusdeckApi {
    var itemCalls = 0
    override suspend fun profiles() = error("unused")
    override suspend fun profile(p: String) = profile
    override suspend fun items(p: String, box: String): ApiResult<ItemsResponse> {
        itemCalls++
        return ApiResult.Ok(ItemsResponse(items, "t"))
    }
    override suspend fun action(p: String, box: String, req: ActionRequest): ApiResult<ActionResponse> = error("unused")
    override suspend fun drop(p: String, box: String, req: DropRequest, key: String): ApiResult<DropResponse> = error("unused")
    override suspend fun capture(p: String, req: CaptureRequest, key: String) = error("unused")
    override suspend fun reminders(p: String, since: OffsetDateTime) = error("unused")
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr-w411dp-h891dp")
class BoardScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(api: FocusdeckApi, onAuthLost: () -> Unit = {}) = rule.setContent {
        MaterialTheme {
            BoardScreen(
                vm = viewModel<BoardViewModel> { BoardViewModel(api, "main") },
                ui = NO_PREFS,
                actions = BoardActions({}, {}, { _, _ -> }, onAuthLost),
                openItem = null,
            )
        }
    }

    @Test
    fun unauthorizedCallsOnAuthLostOnce() {
        var lost = 0
        show(ScriptedApi(ApiResult.Err(ApiFailure.Server(401, null, "no"))), onAuthLost = { lost++ })
        rule.waitUntil(5_000) { lost > 0 }
        rule.waitForIdle()
        assertEquals(1, lost)
    }

    @Test
    fun loadsProfileAndItemsOnStart() {
        val profile = ProfileView("main", null, listOf(box("a", "Mono · A")))
        show(ScriptedApi(ApiResult.Ok(profile), listOf(item("a1", "Loaded item"))))
        rule.waitUntil(5_000) {
            rule.onAllNodesWithTextCount("Loaded item") > 0
        }
        rule.onNodeWithText("Loaded item").assertIsDisplayed()
    }

    @Test
    fun leavingTheBoardStopsPolling() {
        val api = ScriptedApi(ApiResult.Ok(ProfileView("main", null, listOf(box("a", "Mono · A")))))
        var onBoard by mutableStateOf(true)
        rule.setContent {
            MaterialTheme {
                if (onBoard) {
                    BoardScreen(
                        vm = viewModel<BoardViewModel> { BoardViewModel(api, "main") },
                        ui = NO_PREFS,
                        actions = BoardActions({}, {}, { _, _ -> }, {}),
                        openItem = null,
                    )
                }
            }
        }
        rule.waitUntil(5_000) { api.itemCalls > 0 }
        onBoard = false
        rule.waitForIdle()
        val before = api.itemCalls
        idleMain(150)
        rule.waitForIdle()
        assertEquals(before, api.itemCalls)
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String): Int =
    onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
