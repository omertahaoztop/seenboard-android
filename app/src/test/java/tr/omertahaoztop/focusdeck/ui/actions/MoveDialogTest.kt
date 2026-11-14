package tr.omertahaoztop.focusdeck.ui.actions

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr-w411dp-h891dp")
class MoveDialogTest {
    @get:Rule
    val rule = createComposeRule()

    private val boxes = listOf(
        testBox("a", "Mono · Alfa", DONE_ONLY),
        testBox("b", "Mono · Bravo", DONE_ONLY),
        testBox("c", "Kişisel · Charlie", DONE_ONLY),
        testBox("d", "Kişisel · Delta", NO_DROP),
        testBox("e", "Echo", null),
    )

    @Test
    fun listsAcceptingBoxesExceptSourceUnderGroupHeadings() {
        rule.setContent { MaterialTheme { MoveDialog(boxes, "a", {}, {}) } }
        rule.onNodeWithText("Mono").assertIsDisplayed()
        rule.onNodeWithText("Kişisel").assertIsDisplayed()
        rule.onNodeWithText("Bravo").assertIsDisplayed()
        rule.onNodeWithText("Charlie").assertIsDisplayed()
        rule.onNodeWithText("Alfa").assertDoesNotExist()
        rule.onNodeWithText("Delta").assertDoesNotExist()
        rule.onNodeWithText("Echo").assertDoesNotExist()
    }

    @Test
    fun pickingCallsBackWithBoxId() {
        var picked: String? = null
        rule.setContent { MaterialTheme { MoveDialog(boxes, "a", { picked = it }, {}) } }
        rule.onNodeWithText("Charlie").performClick()
        assertEquals("c", picked)
    }

    @Test
    fun canMoveNeedsAnotherAcceptingBox() {
        assertTrue(canMoveFrom(boxes, "a"))
        assertFalse(canMoveFrom(boxes.filter { it.id in setOf("a", "d", "e") }, "a"))
    }
}
