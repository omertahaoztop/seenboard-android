package tr.omertahaoztop.seenboard.ui.actions

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.lifecycle.viewmodel.compose.viewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tr.omertahaoztop.seenboard.api.SeenboardApi
import tr.omertahaoztop.seenboard.board.BoardViewModel
import tr.omertahaoztop.seenboard.ui.board.BoardActions
import tr.omertahaoztop.seenboard.ui.board.BoardScreen
import tr.omertahaoztop.seenboard.ui.board.NO_PREFS
import tr.omertahaoztop.seenboard.ui.board.item

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr-w411dp-h891dp")
class SwipeDoneTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(api: SeenboardApi) = rule.setContent {
        MaterialTheme {
            BoardScreen(
                vm = viewModel<BoardViewModel> { BoardViewModel(api, "main") },
                ui = NO_PREFS,
                actions = BoardActions({}, {}, { _, _ -> }, {}),
                openItem = null,
            )
        }
    }

    private fun doneApi() = FakeApi(
        listOf(testBox("a", "A", DONE_ONLY)),
        mapOf("a" to listOf(item("a1", "First"), item("a2", "Second"))),
    )

    @Test
    fun swipeHidesItemAndOffersUndo() {
        val api = doneApi()
        show(api)
        rule.waitForText("First")
        rule.onNodeWithText("First").performTouchInput { swipeLeft() }
        rule.waitForText("Bitti: First")
        rule.onNodeWithText("Geri al").assertIsDisplayed()
        rule.onNodeWithText("Second").assertIsDisplayed()
        assertEquals(0, api.actions.size)
    }

    @Test
    fun undoRestoresItemAndNothingIsSent() {
        val api = doneApi()
        show(api)
        rule.waitForText("First")
        rule.onNodeWithText("First").performTouchInput { swipeLeft() }
        rule.waitForText("Geri al")
        rule.onNodeWithText("Geri al").performClick()
        rule.waitForIdle()
        rule.waitForText("First")
        rule.onNodeWithText("First").assertIsDisplayed()
        idleMain(6)
        rule.waitForIdle()
        assertEquals(0, api.actions.size)
    }

    @Test
    fun withoutUndoDoneIsSentAfterTheWindow() {
        val api = doneApi()
        show(api)
        rule.waitForText("First")
        rule.onNodeWithText("First").performTouchInput { swipeLeft() }
        rule.waitForText("Geri al")
        idleMain(6)
        rule.waitForIdle()
        assertEquals(listOf("a" to "done"), api.actions.map { it.first to it.second.action })
    }

    @Test
    fun swipeOnBoxWithoutDoneDoesNothing() {
        val api = FakeApi(listOf(testBox("a", "A", NO_DONE)), mapOf("a" to listOf(item("a1", "First"))))
        show(api)
        rule.waitForText("First")
        rule.onNodeWithText("First").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        idleMain(6)
        rule.waitForIdle()
        rule.onNodeWithText("First").assertIsDisplayed()
        assertEquals(0, api.actions.size)
    }
}
