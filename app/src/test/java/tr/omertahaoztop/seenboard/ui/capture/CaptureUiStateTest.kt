package tr.omertahaoztop.seenboard.ui.capture

import android.app.Application
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import java.io.File
import java.time.OffsetDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tr.omertahaoztop.seenboard.api.ApiFailure
import tr.omertahaoztop.seenboard.api.ApiResult
import tr.omertahaoztop.seenboard.api.NetworkKind
import tr.omertahaoztop.seenboard.capture.CaptureQueue
import tr.omertahaoztop.seenboard.capture.CaptureSender
import tr.omertahaoztop.seenboard.capture.QueuedNote
import tr.omertahaoztop.seenboard.capture.createCaptureQueueStore
import tr.omertahaoztop.seenboard.ui.actions.FakeApi

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr")
class CaptureUiStateTest {
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val api = FakeApi(emptyList(), emptyMap()).apply {
        captureResult = ApiResult.Err(ApiFailure.Network(NetworkKind.CONNECT, "down"))
    }
    private val queue by lazy { CaptureQueue(createCaptureQueueStore(File(tmp.root, "q.json"), CoroutineScope(Job()))) }
    private val handle by lazy { CaptureHandle(CaptureSender(queue) { api to "main" }, queue) {} }
    private lateinit var state: CaptureUiState

    /** A no-op write queues behind any write already sent, so the read sees it. */
    private fun settledNotes(): List<QueuedNote> = runBlocking {
        queue.markFailed("none", "")
        queue.notes.first()
    }

    private fun failedNote(): QueuedNote = runBlocking {
        val note = queue.add("broken text", OffsetDateTime.now(), "tr")
        queue.markFailed(note.id, "Server said no")
        queue.notes.first().single()
    }

    private fun show() = rule.setContent { state = rememberCaptureUiState(handle, {}, {}, {}) }

    @Test
    fun draftAndOpenSheetSurviveRecreation() {
        val tester = StateRestorationTester(rule)
        tester.setContent { state = rememberCaptureUiState(handle, {}, {}, {}) }
        rule.runOnIdle {
            state.open()
            state.type("taslak")
        }
        tester.emulateSavedInstanceStateRestore()
        rule.runOnIdle {
            assertEquals("taslak", state.text)
            assertTrue(state.sheetOpen)
        }
    }

    @Test
    fun editDoesNotOverwriteADraft() {
        val failed = failedNote()
        show()
        rule.runOnIdle {
            state.type("taslak")
            state.edit(failed)
        }
        rule.runOnIdle {
            assertEquals("taslak", state.text)
            assertEquals("Önce yazdığınız notu gönderin ya da silin.", state.error)
            assertTrue(state.sheetOpen)
        }
        assertEquals(listOf(failed), settledNotes())
    }

    @Test
    fun editRemovesTheFailedRecordOnlyOnceTheEditedNoteIsQueued() {
        val failed = failedNote()
        show()
        rule.runOnIdle { state.edit(failed) }
        rule.waitForIdle()
        assertEquals("broken text", state.text)
        assertEquals(listOf(failed), settledNotes())
        rule.runOnIdle {
            state.type("fixed text")
            state.submit()
        }
        rule.waitUntil(5_000) { !state.sheetOpen }
        val left = settledNotes()
        assertEquals(listOf("fixed text"), left.map { it.text })
        assertNull(left.single().failed)
    }

    @Test
    fun clearingTheEditedTextKeepsTheFailedRecord() {
        val failed = failedNote()
        show()
        rule.runOnIdle {
            state.edit(failed)
            state.type("")
            state.type("another note")
            state.submit()
        }
        rule.waitUntil(5_000) { !state.sheetOpen }
        assertEquals(listOf("broken text", "another note"), settledNotes().map { it.text })
    }
}
