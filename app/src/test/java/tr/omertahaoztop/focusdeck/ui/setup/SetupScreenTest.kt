package tr.omertahaoztop.focusdeck.ui.setup

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SetupScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(savedUrl: String) = rule.setContent {
        SetupForm(
            initialUrl = savedUrl,
            busy = false,
            error = null,
            onConnect = { _, _ -> },
        )
    }

    @Test
    fun tokenFieldIsMasked() {
        show("")
        rule.onNodeWithTag(TOKEN_TAG).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
    }

    @Test
    fun savedAddressIsPrefilled() {
        show("https://deck.example/")
        rule.onNodeWithTag(URL_TAG).assertTextContains("https://deck.example/")
    }
}
