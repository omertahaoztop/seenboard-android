package tr.omertahaoztop.focusdeck.capture

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tr.omertahaoztop.focusdeck.api.ApiFailure
import tr.omertahaoztop.focusdeck.api.ApiResult
import tr.omertahaoztop.focusdeck.api.CaptureRequest
import tr.omertahaoztop.focusdeck.api.CaptureResponse
import tr.omertahaoztop.focusdeck.api.ErrorCode
import tr.omertahaoztop.focusdeck.api.FocusdeckApi
import tr.omertahaoztop.focusdeck.api.Item
import tr.omertahaoztop.focusdeck.api.NetworkKind
import java.io.File
import java.lang.reflect.Proxy
import java.time.OffsetDateTime

class CaptureSenderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val ok = CaptureResponse("b", Item(id = "i", title = "t"))
    private fun server(status: Int, code: ErrorCode?) =
        ApiResult.Err(ApiFailure.Server(status, code, "msg"))

    private class Call(val key: String, val req: CaptureRequest)

    private fun fakeApi(calls: MutableList<Call>, answers: ArrayDeque<ApiResult<CaptureResponse>>): FocusdeckApi =
        Proxy.newProxyInstance(FocusdeckApi::class.java.classLoader, arrayOf(FocusdeckApi::class.java)) { _, m, args ->
            check(m.name == "capture") { "unexpected ${m.name}" }
            calls += Call(args[2] as String, args[1] as CaptureRequest)
            answers.removeFirst()
        } as FocusdeckApi

    private fun queue() = CaptureQueue(createCaptureQueueStore(File(tmp.root, "q.json"), CoroutineScope(Job())))

    private fun sender(q: CaptureQueue, calls: MutableList<Call>, vararg answers: ApiResult<CaptureResponse>) =
        fakeApi(calls, ArrayDeque(answers.toList())).let { api -> CaptureSender(q) { api to "p" } }

    @Test
    fun fateTable() {
        assertEquals(NoteFate.SENT, fateOf(ApiResult.Ok(ok)))
        listOf(ErrorCode.INVALID, ErrorCode.KEY_REUSED, ErrorCode.UNSUPPORTED, ErrorCode.NOT_FOUND).forEach {
            assertEquals(it.name, NoteFate.FAILED, fateOf(server(400, it)))
        }
        assertEquals(NoteFate.AUTH, fateOf(server(401, ErrorCode.UNAUTHORIZED)))
        listOf(ErrorCode.IN_PROGRESS, ErrorCode.PLUGIN, ErrorCode.INTERNAL).forEach {
            assertEquals(it.name, NoteFate.KEEP, fateOf(server(500, it)))
        }
        assertEquals(NoteFate.KEEP, fateOf(server(503, null)))
        assertEquals(NoteFate.KEEP, fateOf(server(403, null)))
        assertEquals(NoteFate.KEEP, fateOf(ApiResult.Err(ApiFailure.Network(NetworkKind.DNS, "d"))))
        assertEquals(NoteFate.KEEP, fateOf(ApiResult.Err(ApiFailure.Uncertain("u"))))
    }

    @Test
    fun retryUsesSameKey() = runBlocking {
        val q = queue()
        val calls = mutableListOf<Call>()
        val api = fakeApi(calls, ArrayDeque(listOf(ApiResult.Err(ApiFailure.Uncertain("u")), ApiResult.Ok(ok))))
        val s = CaptureSender(q) { api to "p" }
        assertEquals(SendOutcome.Queued, s.submit("hi", OffsetDateTime.now(), "en"))
        assertEquals(false, s.drain())
        assertEquals(2, calls.size)
        assertEquals(calls[0].key, calls[1].key)
        assertEquals(calls[0].req, calls[1].req)
        assertTrue(q.notes.first().isEmpty())
    }

    @Test
    fun keepResultAsksForRetry() = runBlocking {
        val q = queue()
        val calls = mutableListOf<Call>()
        val s = sender(q, calls, ApiResult.Err(ApiFailure.Uncertain("u")), ApiResult.Err(ApiFailure.Uncertain("u")))
        s.submit("hi", OffsetDateTime.now(), "en")
        assertTrue(s.drain())
        assertEquals(1, q.notes.first().size)
    }

    @Test
    fun foregroundRejectRemovesNote() = runBlocking {
        val q = queue()
        val s = sender(q, mutableListOf(), server(409, ErrorCode.KEY_REUSED))
        assertEquals(SendOutcome.Rejected("hi", "msg"), s.submit("hi", OffsetDateTime.now(), "en"))
        assertTrue(q.notes.first().isEmpty())
    }

    @Test
    fun backgroundRejectMarksFailed() = runBlocking {
        val q = queue()
        val calls = mutableListOf<Call>()
        val s = sender(q, calls, ApiResult.Err(ApiFailure.Uncertain("u")), server(400, ErrorCode.UNSUPPORTED))
        s.submit("hi", OffsetDateTime.now(), "en")
        assertEquals(false, s.drain())
        assertEquals("msg", q.notes.first().single().failed)
        assertEquals(false, s.drain())
        assertEquals(2, calls.size)
    }

    @Test
    fun authKeepsNote() = runBlocking {
        val q = queue()
        val s = sender(q, mutableListOf(), server(401, ErrorCode.UNAUTHORIZED))
        assertEquals(SendOutcome.AuthLost, s.submit("hi", OffsetDateTime.now(), "en"))
        assertEquals(1, q.notes.first().size)
        assertEquals(null, q.notes.first().single().failed)
    }

    @Test
    fun noConnectionQueues() = runBlocking {
        val q = queue()
        assertEquals(SendOutcome.Queued, CaptureSender(q) { null }.submit("hi", OffsetDateTime.now(), "en"))
        assertEquals(1, q.notes.first().size)
    }

    @Test
    fun deviceLangMapsLocale() {
        assertEquals("tr", deviceLang(java.util.Locale.forLanguageTag("tr-TR")))
        assertEquals("en", deviceLang(java.util.Locale.GERMANY))
    }
}
