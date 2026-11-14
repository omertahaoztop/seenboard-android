package tr.omertahaoztop.seenboard.ui.setup

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr")
class SetupScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private var cancels = 0
    private lateinit var back: OnBackPressedDispatcher

    private fun show(savedUrl: String, canCancel: Boolean = false) = rule.setContent {
        back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
        SetupForm(
            initialUrl = savedUrl,
            busy = false,
            error = null,
            onConnect = { _, _ -> },
            onCancel = if (canCancel) ({ cancels++ }) else null,
        )
    }

    @Test
    fun cancelAndBackLeaveSetupWhenAConnectionExists() {
        show("https://deck.example/", canCancel = true)
        rule.onNodeWithText("İptal").performClick()
        assertEquals(1, cancels)
        rule.runOnIdle { back.onBackPressed() }
        assertEquals(2, cancels)
    }

    @Test
    fun firstSetupOffersNoCancel() {
        show("")
        rule.onNodeWithText("İptal").assertDoesNotExist()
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
