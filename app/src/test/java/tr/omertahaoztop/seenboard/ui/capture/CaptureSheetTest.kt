package tr.omertahaoztop.seenboard.ui.capture

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import java.time.OffsetDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tr.omertahaoztop.seenboard.api.ApiFailure
import tr.omertahaoztop.seenboard.api.ApiResult
import tr.omertahaoztop.seenboard.api.CaptureResponse
import tr.omertahaoztop.seenboard.api.ErrorCode
import tr.omertahaoztop.seenboard.api.Item
import tr.omertahaoztop.seenboard.api.NetworkKind
import tr.omertahaoztop.seenboard.board.BoardViewModel
import tr.omertahaoztop.seenboard.capture.CaptureQueue
import tr.omertahaoztop.seenboard.capture.CaptureSender
import tr.omertahaoztop.seenboard.capture.createCaptureQueueStore
import tr.omertahaoztop.seenboard.ui.actions.DONE_ONLY
import tr.omertahaoztop.seenboard.ui.actions.FakeApi
import tr.omertahaoztop.seenboard.ui.actions.testBox
import tr.omertahaoztop.seenboard.ui.actions.waitForText
import tr.omertahaoztop.seenboard.ui.board.BoardActions
import tr.omertahaoztop.seenboard.ui.board.BoardScreen
import tr.omertahaoztop.seenboard.ui.board.NO_PREFS
import tr.omertahaoztop.seenboard.ui.board.item

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr-w411dp-h891dp")
class CaptureSheetTest {
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val api = FakeApi(
        listOf(testBox("a", "Mono · Alfa", DONE_ONLY)),
        mapOf("a" to listOf(item("a1", "Existing"))),
    )
    private lateinit var queue: CaptureQueue
    private var drains = 0
    private var authLost = 0

    private fun show() {
        queue = CaptureQueue(createCaptureQueueStore(File(tmp.root, "q.json"), CoroutineScope(Job())))
        val sender = CaptureSender(queue) { api to "main" }
        rule.setContent {
            MaterialTheme {
                BoardScreen(
                    vm = viewModel<BoardViewModel> { BoardViewModel(api, "main") },
                    ui = NO_PREFS,
                    actions = BoardActions({}, {}, { _, _ -> }, { authLost++ }),
                    openItem = null,
                    capture = CaptureHandle(sender, queue) { drains++ },
                )
            }
        }
        rule.waitForText("Existing")
    }

    private fun openSheet() {
        rule.onNodeWithContentDescription("Not ekle").performClick()
    }

    private fun typeAndSend(text: String) {
        rule.onNodeWithTag("capture-field").performTextInput(text)
        rule.onNodeWithText("Ekle").performClick()
    }

    private fun notes() = runBlocking { queue.notes.first() }

    @Test
    fun plusOpensSheetWithFocusedFieldAndHint() {
        show()
        openSheet()
        rule.onNodeWithTag("capture-field").assertIsFocused()
        rule.onNodeWithText("// açıklama  #etiket  @kimden  yarın 9:00").assertIsDisplayed()
    }

    @Test
    fun sentShowsTitleAndBox() {
        api.captureResult = ApiResult.Ok(CaptureResponse("a", Item("n1", "Yeni not")))
        show()
        openSheet()
        typeAndSend("yeni not yarın")
        rule.waitForText("Eklendi: Yeni not → Mono · Alfa")
        assertEquals(0, notes().size)
    }

    @Test
    fun queuedSaysSoAndSchedulesDrain() {
        api.captureResult = ApiResult.Err(ApiFailure.Network(NetworkKind.CONNECT, "down"))
        show()
        openSheet()
        typeAndSend("bekleyen")
        rule.waitForText("Kuyruğa alındı")
        assertEquals(1, drains)
        assertEquals(1, notes().size)
    }

    @Test
    fun rejectedPutsTextBackAndShowsError() {
        api.captureResult = ApiResult.Err(ApiFailure.Server(400, ErrorCode.INVALID, "Bad syntax"))
        show()
        openSheet()
        typeAndSend("kötü not")
        rule.waitForText("Bad syntax")
        rule.onNodeWithTag("capture-field").assertTextContains("kötü not")
        assertEquals(0, notes().size)
    }

    @Test
    fun authLostLeavesNoteQueuedAndReports() {
        api.captureResult = ApiResult.Err(ApiFailure.Server(401, ErrorCode.UNAUTHORIZED, "no"))
        show()
        openSheet()
        typeAndSend("kalsın")
        rule.waitUntil(5_000) { authLost > 0 }
        assertEquals(1, notes().size)
    }

    private fun seed() = runBlocking {
        val now = OffsetDateTime.now()
        queue.add("one", now, "tr")
        queue.add("two", now, "tr")
        val bad = queue.add("broken text", now, "tr")
        queue.markFailed(bad.id, "Server said no")
        bad
    }

    @Test
    fun queueLineCountsPendingAndFailed() {
        show()
        seed()
        rule.waitForText("2 not gönderilmeyi bekliyor")
        rule.onNodeWithText("1 not gönderilemedi").assertIsDisplayed()
    }

    @Test
    fun editMovesTextIntoFieldAndDeletesRecordOnceSent() {
        api.captureResult = ApiResult.Ok(CaptureResponse("a", Item("n1", "broken text")))
        show()
        seed()
        rule.waitForText("1 not gönderilemedi")
        rule.onNodeWithText("1 not gönderilemedi").performClick()
        rule.onNodeWithText("broken text").assertIsDisplayed()
        rule.onNodeWithText("Server said no").assertIsDisplayed()
        rule.onNodeWithText("Düzenle").performClick()
        rule.onNodeWithTag("capture-field").assertTextContains("broken text")
        assertEquals(3, notes().size)
        rule.onNodeWithText("Ekle").performClick()
        rule.waitUntil(5_000) { notes().none { it.text == "broken text" } }
        assertEquals(2, notes().size)
    }

    @Test
    fun deleteDropsRecord() {
        show()
        seed()
        rule.waitForText("1 not gönderilemedi")
        rule.onNodeWithText("1 not gönderilemedi").performClick()
        rule.onNodeWithText("Sil").performClick()
        rule.waitUntil(5_000) { notes().none { it.text == "broken text" } }
        assertEquals(2, notes().size)
    }
}
