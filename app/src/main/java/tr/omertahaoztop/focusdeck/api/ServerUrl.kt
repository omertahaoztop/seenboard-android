package tr.omertahaoztop.focusdeck.api

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class UrlProblem { NOT_A_URL, HTTP_NOT_ALLOWED }

class UrlProblemException(val problem: UrlProblem) : Exception(problem.name)

private val localHosts = setOf("localhost", "127.0.0.1", "::1", "10.0.2.2")

fun parseServerUrl(input: String, allowLocalHttp: Boolean): Result<HttpUrl> {
    val url = input.trim().toHttpUrlOrNull()
        ?: return Result.failure(UrlProblemException(UrlProblem.NOT_A_URL))
    if (!url.isHttps && !(allowLocalHttp && url.host in localHosts)) {
        return Result.failure(UrlProblemException(UrlProblem.HTTP_NOT_ALLOWED))
    }
    return Result.success(url)
}
