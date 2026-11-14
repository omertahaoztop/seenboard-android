package tr.omertahaoztop.seenboard.ui.actions

import android.app.Application
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.lifecycle.viewmodel.compose.viewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tr.omertahaoztop.seenboard.board.BoardViewModel
import tr.omertahaoztop.seenboard.ui.board.BoardActions
import tr.omertahaoztop.seenboard.ui.board.BoardScreen
import tr.omertahaoztop.seenboard.ui.board.NO_PREFS
import tr.omertahaoztop.seenboard.ui.board.item

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr-w411dp-h891dp")
class ConfigurationChangeTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    @Test
    fun pendingDoneSurvivesAConfigurationChange() {
        val api = FakeApi(listOf(testBox("a", "A", DONE_ONLY)), mapOf("a" to listOf(item("a1", "First"))))
        val content: @Composable () -> Unit = {
            MaterialTheme {
                BoardScreen(
                    vm = viewModel<BoardViewModel> { BoardViewModel(api, "main") },
                    ui = NO_PREFS,
                    actions = BoardActions({}, {}, { _, _ -> }, {}),
                    openItem = null,
                )
            }
        }
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent(content = content)
        rule.waitForText("First")
        rule.onNodeWithText("First").performTouchInput { swipeLeft() }
        rule.waitForText("Bitti: First")

        val rotated = Configuration(controller.get().resources.configuration).apply {
            orientation = Configuration.ORIENTATION_LANDSCAPE
        }
        controller.configurationChange(rotated)
        controller.get().setContent(content = content)
        controller.visible()
        rule.waitForText("Bitti: First")
        assertEquals(0, api.actions.size)

        idleMain(6)
        rule.waitForIdle()
        assertEquals(listOf("a" to "done"), api.actions.map { it.first to it.second.action })
    }
}
