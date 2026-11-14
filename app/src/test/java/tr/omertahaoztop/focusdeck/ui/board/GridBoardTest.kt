package tr.omertahaoztop.focusdeck.ui.board

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tr.omertahaoztop.focusdeck.board.BoardState

private fun gridState() = boardState(
    box("a", "Mono · A", row = 0, col = 0, width = 1, height = 1) to listOf(item("a1", "Alpha")),
    box("b", "Mono · B", row = 0, col = 2, width = 1, height = 2) to listOf(item("b1", "Beta")),
)

private fun BoardState.render(rule: androidx.compose.ui.test.junit4.ComposeContentTestRule) = rule.setContent {
    MaterialTheme {
        BoardContent(
            state = this,
            ui = NO_PREFS,
            actions = BoardActions({}, {}, { _, _ -> }, {}),
            openItem = null,
            onRefresh = {},
            onDone = { _, _ -> },
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr-w841dp-h701dp")
class GridBoardTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun wideScreenUsesGridWithBoxesAtTheirCells() {
        gridState().render(rule)
        rule.onNodeWithTag("grid").assertIsDisplayed()
        rule.onNodeWithTag("box-a").assertLeftPositionInRootIsEqualTo(0.dp)
        val a = rule.onNodeWithTag("box-a").fetchSemanticsNode().boundsInRoot
        val b = rule.onNodeWithTag("box-b").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertEquals(a.top, b.top, 0.5f)
        org.junit.Assert.assertTrue(b.left > a.right)
        org.junit.Assert.assertTrue(b.height > a.height * 1.5f)
    }

    @Test
    fun itemTapOpensBottomSheetDetail() {
        gridState().render(rule)
        rule.onNodeWithText("Alpha").performClick()
        rule.onNodeWithText("Bitti").assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr-w673dp-h420dp")
class ShortLandscapeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun shortWindowFallsBackToList() {
        gridState().render(rule)
        rule.onAllNodesWithTag("grid").assertCountEquals(0)
        rule.onNodeWithText("Alpha").assertIsDisplayed()
    }
}
