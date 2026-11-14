package tr.omertahaoztop.focusdeck.api

enum class ErrorCode { UNAUTHORIZED, NOT_FOUND, INVALID, UNSUPPORTED, KEY_REUSED, IN_PROGRESS, PLUGIN, INTERNAL }

enum class NetworkKind { DNS, CONNECT, TLS }

sealed interface ApiFailure {
    data class Server(val status: Int, val code: ErrorCode?, val message: String) : ApiFailure
    data class Network(val kind: NetworkKind, val detail: String) : ApiFailure
    data class Uncertain(val detail: String) : ApiFailure
}

sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>
    data class Err(val failure: ApiFailure) : ApiResult<Nothing>
}
