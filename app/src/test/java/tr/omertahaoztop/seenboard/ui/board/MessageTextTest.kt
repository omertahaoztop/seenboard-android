package tr.omertahaoztop.seenboard.ui.board

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tr.omertahaoztop.seenboard.api.ApiFailure
import tr.omertahaoztop.seenboard.api.ErrorCode
import tr.omertahaoztop.seenboard.api.NetworkKind
import tr.omertahaoztop.seenboard.board.BoardMessage

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr")
class MessageTextTest {
    @get:Rule
    val rule = createComposeRule()

    private fun assertText(message: BoardMessage, expected: String) {
        rule.setContent { Text(messageText(message).orEmpty()) }
        rule.onNodeWithText(expected).assertExists()
    }

    @Test
    fun doneFailureIsLocalized() = assertText(
        BoardMessage.DoneFailed("Rapor", ApiFailure.Network(NetworkKind.CONNECT, "ConnectException")),
        "“Rapor” bitirilemedi: Sunucuya bağlanılamadı.",
    )

    @Test
    fun serverFailureWithoutErrorBodyIsLocalized() = assertText(
        BoardMessage.ActionFailed(ApiFailure.Server(500, null, "HTTP 500"), null),
        "Sunucu bir hata döndürdü.",
    )

    @Test
    fun serverFailureWithErrorBodyShowsTheServerMessage() = assertText(
        BoardMessage.ActionFailed(ApiFailure.Server(502, ErrorCode.PLUGIN, "plugin down"), null),
        "plugin down",
    )

    @Test
    fun failedRelistIsUnconfirmed() = assertText(BoardMessage.DoneUnconfirmed("Rapor"), "Bitip bitmediği doğrulanamadı")
}
