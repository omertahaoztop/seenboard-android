package tr.omertahaoztop.seenboard.capture

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tr.omertahaoztop.seenboard.api.ApiFailure
import tr.omertahaoztop.seenboard.api.ApiResult
import tr.omertahaoztop.seenboard.api.CaptureRequest
import tr.omertahaoztop.seenboard.api.CaptureResponse
import tr.omertahaoztop.seenboard.api.ErrorCode
import tr.omertahaoztop.seenboard.api.SeenboardApi
import tr.omertahaoztop.seenboard.api.Item
import tr.omertahaoztop.seenboard.api.NetworkKind
import java.io.File
import java.lang.reflect.Proxy
import java.time.OffsetDateTime

class CaptureSenderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val ok = CaptureResponse("b", Item(id = "i", title = "t"))
    private val uncertain = ApiResult.Err(ApiFailure.Uncertain("u"))
    private fun server(status: Int, code: ErrorCode?) =
        ApiResult.Err(ApiFailure.Server(status, code, "msg"))

    private class Call(val key: String, val req: CaptureRequest)

    private fun fakeApi(calls: MutableList<Call>, vararg answers: ApiResult<CaptureResponse>): SeenboardApi {
        val queue = ArrayDeque(answers.toList())
        return Proxy.newProxyInstance(SeenboardApi::class.java.classLoader, arrayOf(SeenboardApi::class.java)) { _, m, args ->
            check(m.name == "capture") { "unexpected ${m.name}" }
            calls += Call(args[2] as String, args[1] as CaptureRequest)
            queue.removeFirst()
        } as SeenboardApi
    }

    private fun queue() = CaptureQueue(createCaptureQueueStore(File(tmp.root, "q.json"), CoroutineScope(Job())))

    private fun sender(q: CaptureQueue, calls: MutableList<Call>, vararg answers: ApiResult<CaptureResponse>) =
        fakeApi(calls, *answers).let { api -> CaptureSender(q) { api to "p" } }

    @Test
    fun fateTable() {
        assertEquals(NoteFate.SENT, fateOf(ApiResult.Ok(ok)))
        listOf(ErrorCode.INVALID, ErrorCode.KEY_REUSED, ErrorCode.UNSUPPORTED, ErrorCode.NOT_FOUND).forEach {
            assertEquals(it.name, NoteFate.FAILED, fateOf(server(400, it)))
        }
        assertEquals(NoteFate.AUTH, fateOf(server(401, ErrorCode.UNAUTHORIZED)))
        assertEquals(NoteFate.AUTH, fateOf(server(401, null)))
        listOf(ErrorCode.IN_PROGRESS, ErrorCode.PLUGIN, ErrorCode.INTERNAL).forEach {
            assertEquals(it.name, NoteFate.KEEP, fateOf(server(500, it)))
        }
        assertEquals(NoteFate.KEEP, fateOf(server(503, null)))
        assertEquals(NoteFate.KEEP, fateOf(server(403, null)))
        assertEquals(NoteFate.KEEP, fateOf(ApiResult.Err(ApiFailure.Network(NetworkKind.DNS, "d"))))
        assertEquals(NoteFate.KEEP, fateOf(uncertain))
    }

    @Test
    fun retryUsesSameKeyAcrossRestart() = runBlocking {
        val file = File(tmp.root, "q.json")
        val job1 = Job()
        val q1 = CaptureQueue(createCaptureQueueStore(file, CoroutineScope(job1)))
        val calls = mutableListOf<Call>()
        val s1 = CaptureSender(q1) { fakeApi(calls, uncertain) to "p" }
        assertEquals(SendOutcome.Queued, s1.submit("hi", OffsetDateTime.now(), "en"))
        val id = q1.notes.first().single().id
        assertEquals(id, calls[0].key)
        job1.cancelAndJoin()

        val q2 = CaptureQueue(createCaptureQueueStore(file, CoroutineScope(Job())))
        val s2 = CaptureSender(q2) { fakeApi(calls, ok.let { ApiResult.Ok(it) }) to "p" }
        assertEquals(false, s2.drain())
        assertEquals(2, calls.size)
        assertEquals(id, calls[1].key)
        assertEquals(calls[0].req, calls[1].req)
        assertTrue(q2.notes.first().isEmpty())
    }

    @Test
    fun keepResultAsksForRetry() = runBlocking {
        val q = queue()
        val s = sender(q, mutableListOf(), uncertain, uncertain)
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
        val s = sender(q, calls, uncertain, server(400, ErrorCode.UNSUPPORTED))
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
        assertNull(q.notes.first().single().failed)
    }

    @Test
    fun drainStopsOnAuth() = runBlocking {
        val q = queue()
        q.add("a", OffsetDateTime.now(), "en")
        q.add("b", OffsetDateTime.now(), "en")
        val calls = mutableListOf<Call>()
        val s = sender(q, calls, server(401, null))
        assertEquals(false, s.drain())
        assertEquals(1, calls.size)
        val left = q.notes.first()
        assertEquals(2, left.size)
        assertTrue(left.all { it.failed == null })
    }

    @Test
    fun drainWithoutConnectionKeepsNotes() = runBlocking {
        val q = queue()
        q.add("a", OffsetDateTime.now(), "en")
        assertEquals(false, CaptureSender(q) { null }.drain())
        assertEquals(1, q.notes.first().size)
    }

    @Test
    fun drainStopsOnNetworkFailureAndRetries() = runBlocking {
        val q = queue()
        q.add("a", OffsetDateTime.now(), "en")
        q.add("b", OffsetDateTime.now(), "en")
        val calls = mutableListOf<Call>()
        val s = sender(q, calls, ApiResult.Err(ApiFailure.Network(NetworkKind.CONNECT, "c")))
        assertTrue(s.drain())
        assertEquals(1, calls.size)
        assertEquals(2, q.notes.first().size)
    }

    @Test
    fun noteAddedDuringDrainRequestsAnotherPass() = runBlocking {
        val q = queue()
        q.add("a", OffsetDateTime.now(), "en")
        val api = Proxy.newProxyInstance(SeenboardApi::class.java.classLoader, arrayOf(SeenboardApi::class.java)) { _, _, _ ->
            runBlocking { q.add("late", OffsetDateTime.now(), "en") }
            ApiResult.Ok(ok)
        } as SeenboardApi
        assertTrue(CaptureSender(q) { api to "p" }.drain())
        assertEquals(listOf("late"), q.notes.first().map { it.text })
    }

    @Test
    fun noConnectionQueues() = runBlocking {
        val q = queue()
        assertEquals(SendOutcome.Queued, CaptureSender(q) { null }.submit("hi", OffsetDateTime.now(), "en"))
        assertEquals(1, q.notes.first().size)
    }

    @Test
    fun sentNotesSignalOncePerSubmitAndOncePerDrain() = runBlocking {
        val q = queue()
        val calls = mutableListOf<Call>()
        val api = fakeApi(calls, ApiResult.Ok(ok), uncertain, ApiResult.Ok(ok), ApiResult.Ok(ok), uncertain, uncertain)
        var signals = 0
        val s = CaptureSender(q, onSent = { signals++ }) { api to "p" }
        s.submit("a", OffsetDateTime.now(), "en")
        assertEquals(1, signals)
        s.submit("b", OffsetDateTime.now(), "en")
        q.add("c", OffsetDateTime.now(), "en")
        assertEquals(1, signals)
        assertEquals(false, s.drain())
        assertEquals(2, signals)
        s.submit("d", OffsetDateTime.now(), "en")
        assertEquals(true, s.drain())
        assertEquals(2, signals)
    }

    @Test
    fun deviceLangMapsLocale() {
        assertEquals("tr", deviceLang(java.util.Locale.forLanguageTag("tr-TR")))
        assertEquals("en", deviceLang(java.util.Locale.GERMANY))
    }
}
