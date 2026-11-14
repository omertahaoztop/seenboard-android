package tr.omertahaoztop.focusdeck.ui.detail

import android.app.Application
import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tr.omertahaoztop.focusdeck.api.Item
import tr.omertahaoztop.focusdeck.api.Link

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr")
class ItemDetailTest {
    @get:Rule
    val rule = createComposeRule()

    private val item = Item(
        "x", "Title x", subtitle = "Sub", description = "Long text", labels = listOf("a", "b"),
        from = "Ayşe", due = "2026-11-20", links = listOf(Link("Docs", "https://example.com/d")),
    )

    private fun show(canDone: Boolean, canMove: Boolean = false, onDone: () -> Unit = {}) = rule.setContent {
        MaterialTheme { ItemDetail("Box", item, canDone, canMove, onDone, {}) }
    }

    @Test
    fun doneButtonHiddenWhenNotSupported() {
        show(canDone = false)
        rule.onAllNodesWithText("Bitti").assertCountEquals(0)
        rule.onNodeWithText("Title x").assertIsDisplayed()
    }

    @Test
    fun doneButtonCallsBack() {
        var done = 0
        show(canDone = true, onDone = { done++ })
        rule.onNodeWithText("Bitti").performClick()
        assertEquals(1, done)
    }

    @Test
    fun linkStartsViewIntent() {
        show(canDone = true)
        rule.onNodeWithText("Docs").performClick()
        val started = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals("https://example.com/d", started.dataString)
    }
}
