package tr.omertahaoztop.focusdeck.api

import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HttpFocusdeckApiTest {
    private lateinit var server: MockWebServer
    private lateinit var api: HttpFocusdeckApi

    @Before fun setUp() {
        server = MockWebServer().also { it.start() }
        api = HttpFocusdeckApi(server.url("/"), "t0k")
    }

    @After fun tearDown() = server.shutdown()

    private fun ok(body: String) = MockResponse().setBody(body).addHeader("Content-Type", "application/json")

    private val itemJson = """{"id":"i","title":"T"}"""

    @Test fun sendsBearerToken() = runBlocking {
        server.enqueue(ok("""{"profiles":["a"]}"""))
        val r = api.profiles()
        assertEquals("Bearer t0k", server.takeRequest().getHeader("Authorization"))
        assertEquals(listOf("a"), (r as ApiResult.Ok).value.profiles)
    }

    @Test fun mapsErrorBody() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(422).setBody("""{"error":{"code":"KEY_REUSED","message":"m"}}"""))
        val r = api.profiles() as ApiResult.Err
        assertEquals(ApiFailure.Server(422, ErrorCode.KEY_REUSED, "m"), r.failure)
    }

    @Test fun mapsNonApiBody() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403).setBody("<html>secret page</html>"))
        val r = api.profiles() as ApiResult.Err
        assertEquals(ApiFailure.Server(403, null, "HTTP 403"), r.failure)
    }

    @Test fun readTimeoutIsUncertain() = runBlocking {
        val slow = HttpFocusdeckApi(
            server.url("/"), "t0k",
            OkHttpClient.Builder().callTimeout(300, TimeUnit.MILLISECONDS).build(),
        )
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val r = slow.profiles() as ApiResult.Err
        assertTrue(r.failure.toString(), r.failure is ApiFailure.Uncertain)
    }

    @Test fun refusedConnectionIsNetwork() = runBlocking {
        val url = server.url("/")
        server.shutdown()
        val r = HttpFocusdeckApi(url, "t0k").profiles() as ApiResult.Err
        assertEquals(NetworkKind.CONNECT, (r.failure as ApiFailure.Network).kind)
    }

    @Test fun unknownHostIsDns() = runBlocking {
        val r = HttpFocusdeckApi(okhttp3.HttpUrl.Builder().scheme("http").host("nonexistent.invalid").build(), "t0k")
            .profiles() as ApiResult.Err
        assertEquals(NetworkKind.DNS, (r.failure as ApiFailure.Network).kind)
    }

    @Test fun dropSendsIdempotencyKey() = runBlocking {
        server.enqueue(ok("""{"item":$itemJson}"""))
        api.drop("p", "b", DropRequest(ApiJson.decodeFromString(itemJson)), "key-1")
        val req = server.takeRequest()
        assertEquals("key-1", req.getHeader("Idempotency-Key"))
        assertEquals("/api/v1/profiles/p/boxes/b/drops", req.path)
    }

    @Test fun captureSendsIdempotencyKey() = runBlocking {
        server.enqueue(ok("""{"box":"b","item":$itemJson}"""))
        api.capture("p", CaptureRequest("x", "2026-11-14T05:00:00+03:00", "tr"), "key-2")
        val req = server.takeRequest()
        assertEquals("key-2", req.getHeader("Idempotency-Key"))
        assertEquals("/api/v1/profiles/p/captures", req.path)
    }

    @Test fun actionHasNoIdempotencyKey() = runBlocking {
        server.enqueue(ok("{}"))
        api.action("p", "b", ActionRequest("x", "done"))
        assertNull(server.takeRequest().getHeader("Idempotency-Key"))
    }

    @Test fun pathSegmentsAreEncoded() = runBlocking {
        server.enqueue(ok("""{"name":"a b","boxes":[]}"""))
        api.profile("a b")
        assertEquals("/api/v1/profiles/a%20b", server.takeRequest().path)
    }

    @Test fun remindersSendsSince() = runBlocking {
        server.enqueue(ok("""{"reminders":[]}"""))
        api.reminders("p", OffsetDateTime.parse("2026-11-14T05:00:00+03:00"))
        val req = server.takeRequest()
        assertEquals("2026-11-14T05:00:00+03:00", req.requestUrl!!.queryParameter("since"))
        assertTrue(req.path!!.startsWith("/api/v1/profiles/p/reminders?since="))
        assertTrue(!req.path!!.contains("+"))
    }

    @Test fun reorderArgs() = runBlocking {
        server.enqueue(ok("{}"))
        api.action("p", "b", ActionRequest("x", "reorder", JsonObject(mapOf("position" to JsonPrimitive(2)))))
        assertEquals("""{"item":"x","action":"reorder","args":{"position":2}}""", server.takeRequest().body.readUtf8())
    }
}
