package tr.omertahaoztop.seenboard.ui

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "night")
class ThemeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun nightModeUsesDarkBackgroundAndLightText() {
        var background = 1f
        var text = 0f
        rule.setContent {
            SeenboardTheme {
                background = MaterialTheme.colorScheme.background.luminance()
                text = MaterialTheme.colorScheme.onBackground.luminance()
            }
        }
        rule.waitForIdle()
        assertTrue("background $background", background < 0.2f)
        assertTrue("text $text", text > 0.5f)
    }
}
