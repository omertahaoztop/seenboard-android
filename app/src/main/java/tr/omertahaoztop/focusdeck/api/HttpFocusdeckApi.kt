package tr.omertahaoztop.focusdeck.api

import java.io.IOException
import java.net.ConnectException
import java.net.UnknownHostException
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink

fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .callTimeout(60, TimeUnit.SECONDS)
    .build()

@Serializable
private data class ErrorEnvelope(val error: ErrorBody)

@Serializable
private data class ErrorBody(val code: String, val message: String)

/** Set by a network interceptor, which only runs once a connection exists and the request is about to be written. */
private class Sent {
    @Volatile var value = false
}

/** Keeps OkHttp from silently re-sending a request that may already have been applied. */
private class OneShot(private val delegate: RequestBody) : RequestBody() {
    override fun contentType() = delegate.contentType()
    override fun contentLength() = delegate.contentLength()
    override fun writeTo(sink: BufferedSink) = delegate.writeTo(sink)
    override fun isOneShot() = true
}

private val jsonType = "application/json".toMediaType()

class HttpFocusdeckApi(
    private val base: HttpUrl,
    private val token: String,
    client: OkHttpClient = defaultClient(),
) : FocusdeckApi {
    init {
        require(token.all { it in '!'..'~' }) { "token has invalid characters" }
    }

    private val client: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            chain.request().tag(Sent::class.java)?.value = true
            chain.proceed(chain.request())
        }
        .build()

    override suspend fun profiles() = get<ProfilesResponse>(listOf("profiles"))

    override suspend fun profile(p: String) = get<ProfileView>(listOf("profiles", p))

    override suspend fun items(p: String, box: String) =
        get<ItemsResponse>(listOf("profiles", p, "boxes", box, "items"))

    override suspend fun action(p: String, box: String, req: ActionRequest) =
        post<ActionResponse>(listOf("profiles", p, "boxes", box, "actions"), ApiJson.encodeToString(req), null, oneShot = true)

    override suspend fun drop(p: String, box: String, req: DropRequest, key: String) =
        post<DropResponse>(listOf("profiles", p, "boxes", box, "drops"), ApiJson.encodeToString(req), key)

    override suspend fun capture(p: String, req: CaptureRequest, key: String) =
        post<CaptureResponse>(listOf("profiles", p, "captures"), ApiJson.encodeToString(req), key)

    override suspend fun reminders(p: String, since: OffsetDateTime) = get<RemindersResponse>(
        listOf("profiles", p, "reminders"),
        "since" to DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(since),
    )

    private fun url(segments: List<String>, query: Pair<String, String>? = null): HttpUrl {
        val b = base.newBuilder().addPathSegment("api").addPathSegment("v1")
        segments.forEach { b.addPathSegment(it) }
        if (query != null) b.addQueryParameter(query.first, query.second)
        return b.build()
    }

    private fun builder(url: HttpUrl) = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $token")
        .header("Accept", "application/json")
        .tag(Sent::class.java, Sent())

    private suspend inline fun <reified T> get(
        segments: List<String>,
        query: Pair<String, String>? = null,
    ): ApiResult<T> = send(builder(url(segments, query)).get().build()) { ApiJson.decodeFromString<T>(it) }

    private suspend inline fun <reified T> post(
        segments: List<String>,
        body: String,
        key: String?,
        oneShot: Boolean = false,
    ): ApiResult<T> {
        val requestBody = body.toRequestBody(jsonType)
        val b = builder(url(segments)).post(if (oneShot) OneShot(requestBody) else requestBody)
        if (key != null) b.header("Idempotency-Key", key)
        return send(b.build()) { ApiJson.decodeFromString<T>(it) }
    }

    private suspend fun <T> send(request: Request, decode: (String) -> T): ApiResult<T> =
        withContext(Dispatchers.IO) {
            val call = client.newCall(request)
            try {
                call.await().use { response ->
                    val text = response.body.string()
                    if (response.isSuccessful) {
                        try {
                            ApiResult.Ok(decode(text))
                        } catch (_: IllegalArgumentException) {
                            ApiResult.Err(ApiFailure.Uncertain("unreadable response"))
                        }
                    } else {
                        ApiResult.Err(serverFailure(response.code, text))
                    }
                }
            } catch (e: IOException) {
                ApiResult.Err(ioFailure(e, request.tag(Sent::class.java)?.value == true))
            }
        }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) = cont.resume(response) { _, r, _ -> r.close() }
        })
    }

    private fun serverFailure(status: Int, text: String): ApiFailure.Server {
        val body = try {
            ApiJson.decodeFromString<ErrorEnvelope>(text).error
        } catch (_: IllegalArgumentException) {
            null
        }
        val code = body?.let { b -> ErrorCode.entries.firstOrNull { it.name == b.code } }
        return if (body != null && code != null) {
            ApiFailure.Server(status, code, body.message)
        } else {
            ApiFailure.Server(status, null, "HTTP $status")
        }
    }

    private fun ioFailure(e: IOException, sent: Boolean): ApiFailure {
        val detail = e.javaClass.simpleName
        return when {
            sent -> ApiFailure.Uncertain(detail)
            e is UnknownHostException -> ApiFailure.Network(NetworkKind.DNS, detail)
            e is ConnectException -> ApiFailure.Network(NetworkKind.CONNECT, detail)
            e is SSLException -> ApiFailure.Network(NetworkKind.TLS, detail)
            else -> ApiFailure.Network(NetworkKind.CONNECT, detail)
        }
    }
}
