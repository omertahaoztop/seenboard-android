package tr.omertahaoztop.seenboard.api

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

class HttpSeenboardApiTest {
    private lateinit var server: MockWebServer
    private lateinit var api: HttpSeenboardApi

    @Before fun setUp() {
        server = MockWebServer().also { it.start() }
        api = HttpSeenboardApi(server.url("/"), "t0k")
    }

    @After fun tearDown() = server.shutdown()

    private fun ok(body: String) = MockResponse().setBody(body).addHeader("Content-Type", "application/json")

    private val itemJson = """{"id":"i1","title":"T","subtitle":"s","url":"https://x/y","due":"2026-11-14T17:00:00+03:00",
        "overdue":true,"source":{"plugin":"p","id":"1"},"description":"d","labels":["a","b"],"from":"f",
        "links":[{"label":"l","url":"https://z"}]}"""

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
        val slow = HttpSeenboardApi(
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
        val r = HttpSeenboardApi(url, "t0k").profiles() as ApiResult.Err
        assertEquals(NetworkKind.CONNECT, (r.failure as ApiFailure.Network).kind)
    }

    @Test fun unknownHostIsDns() = runBlocking {
        val dns = okhttp3.Dns { throw java.net.UnknownHostException("x") }
        val client = OkHttpClient.Builder().dns(dns).build()
        val r = HttpSeenboardApi(okhttp3.HttpUrl.Builder().scheme("http").host("deck.test").build(), "t0k", client)
            .profiles() as ApiResult.Err
        assertEquals(NetworkKind.DNS, (r.failure as ApiFailure.Network).kind)
    }

    @Test fun dropSendsIdempotencyKey() = runBlocking {
        server.enqueue(ok("""{"item":$itemJson}"""))
        val item = ApiJson.decodeFromString<Item>(itemJson)
        api.drop("p", "b", DropRequest(item), "key-1")
        val req = server.takeRequest()
        val sent = kotlinx.serialization.json.Json.parseToJsonElement(req.body.readUtf8())
        assertEquals(
            kotlinx.serialization.json.Json.parseToJsonElement("""{"item":$itemJson}"""),
            sent,
        )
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

    @Test fun failureAfterWriteIsUncertainEvenIfConnectException() = runBlocking {
        server.enqueue(ok("{}"))
        val client = OkHttpClient.Builder().addNetworkInterceptor { chain ->
            chain.proceed(chain.request())
            throw java.net.ConnectException("retry failed")
        }.build()
        val r = HttpSeenboardApi(server.url("/"), "t0k", client).profiles() as ApiResult.Err
        assertTrue(r.failure.toString(), r.failure is ApiFailure.Uncertain)
    }

    @Test fun actionIsNotResentAfterConnectionDrop() = runBlocking {
        server.enqueue(ok("""{"profiles":[]}"""))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        server.enqueue(ok("{}"))
        api.profiles()
        val r = api.action("p", "b", ActionRequest("x", "done")) as ApiResult.Err
        assertTrue(r.failure.toString(), r.failure is ApiFailure.Uncertain)
        assertEquals(2, server.requestCount)
    }

    @Test fun redirectIsNotFollowed() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/elsewhere"))
        server.enqueue(ok("{}"))
        val r = api.profiles() as ApiResult.Err
        assertEquals(ApiFailure.Server(302, null, "HTTP 302"), r.failure)
        assertEquals(1, server.requestCount)
    }

    @Test fun permanentRedirectToOtherHostIsNotFollowed() = runBlocking {
        val other = MockWebServer().also { it.start() }
        try {
            server.enqueue(MockResponse().setResponseCode(308).addHeader("Location", other.url("/api/v1/profiles").toString()))
            val r = api.profiles()
            assertEquals(ApiFailure.Server(308, null, "HTTP 308"), (r as ApiResult.Err).failure)
            assertEquals(1, server.requestCount)
            assertEquals(0, other.requestCount)
        } finally {
            other.shutdown()
        }
    }

    @Test fun permanentRedirectOfPostToOtherHostIsNotFollowed() = runBlocking {
        val other = MockWebServer().also { it.start() }
        try {
            server.enqueue(MockResponse().setResponseCode(308).addHeader("Location", other.url("/api/v1/profiles/p/capture").toString()))
            val r = api.capture("p", CaptureRequest("x", "2026-11-14T05:00:00+03:00", "tr"), "key-3")
            assertEquals(ApiFailure.Server(308, null, "HTTP 308"), (r as ApiResult.Err).failure)
            assertEquals(1, server.requestCount)
            assertEquals(0, other.requestCount)
        } finally {
            other.shutdown()
        }
    }

    @Test fun redirectNotFollowedForInjectedClient() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(307).addHeader("Location", "/elsewhere"))
        val injected = OkHttpClient.Builder().followRedirects(true).followSslRedirects(true).build()
        val r = HttpSeenboardApi(server.url("/"), "t0k", injected).profiles() as ApiResult.Err
        assertEquals(ApiFailure.Server(307, null, "HTTP 307"), r.failure)
    }

    @Test fun invalidTokenIsRejectedWithoutEchoing() {
        val e = org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            HttpSeenboardApi(server.url("/"), "bad\ntok\u00e9n")
        }
        assertEquals("token has invalid characters", e.message)
    }

    @Test fun tlsHandshakeFailureBeforeWriteIsTls() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor {
            throw javax.net.ssl.SSLHandshakeException("handshake")
        }.build()
        val r = HttpSeenboardApi(server.url("/"), "t0k", client).profiles() as ApiResult.Err
        assertEquals(r.failure.toString(), NetworkKind.TLS, (r.failure as ApiFailure.Network).kind)
    }

    @Test fun connectTimeoutIsNetworkConnect() = runBlocking {
        val factory = object : javax.net.SocketFactory() {
            private val d = javax.net.SocketFactory.getDefault()
            private fun wrap() = object : java.net.Socket() {
                override fun connect(endpoint: java.net.SocketAddress?, timeout: Int) =
                    throw java.net.SocketTimeoutException("connect timed out")
            }
            override fun createSocket() = wrap()
            override fun createSocket(host: String?, port: Int) = d.createSocket(host, port)
            override fun createSocket(host: String?, port: Int, a: java.net.InetAddress?, p: Int) = d.createSocket(host, port, a, p)
            override fun createSocket(host: java.net.InetAddress?, port: Int) = d.createSocket(host, port)
            override fun createSocket(host: java.net.InetAddress?, port: Int, a: java.net.InetAddress?, p: Int) = d.createSocket(host, port, a, p)
        }
        val client = OkHttpClient.Builder().socketFactory(factory).build()
        val r = HttpSeenboardApi(server.url("/"), "t0k", client).profiles() as ApiResult.Err
        assertEquals(NetworkKind.CONNECT, (r.failure as ApiFailure.Network).kind)
    }

    @Test fun unknownErrorCodeFallsBack() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":{"code":"WEIRD","message":"x"}}"""))
        val r = api.profiles() as ApiResult.Err
        assertEquals(ApiFailure.Server(500, null, "HTTP 500"), r.failure)
    }
}
