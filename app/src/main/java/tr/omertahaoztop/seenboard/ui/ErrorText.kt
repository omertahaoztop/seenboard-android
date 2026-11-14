package tr.omertahaoztop.seenboard.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tr.omertahaoztop.seenboard.R
import tr.omertahaoztop.seenboard.api.ApiFailure
import tr.omertahaoztop.seenboard.api.NetworkKind

@StringRes
fun errorText(failure: ApiFailure): Int = when (failure) {
    is ApiFailure.Network -> when (failure.kind) {
        NetworkKind.DNS -> R.string.error_dns
        NetworkKind.CONNECT -> R.string.error_connect
        NetworkKind.TLS -> R.string.error_tls
    }
    is ApiFailure.Uncertain -> R.string.error_timeout
    is ApiFailure.Server -> when (failure.status) {
        401 -> R.string.error_unauthorized
        403 -> R.string.error_forbidden
        else -> R.string.error_generic
    }
}

@Composable
fun failureText(failure: ApiFailure): String =
    if (failure is ApiFailure.Server && failure.code != null && failure.message.isNotBlank()) failure.message
    else stringResource(errorText(failure))
