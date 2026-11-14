package tr.omertahaoztop.focusdeck.ui

import androidx.annotation.StringRes
import tr.omertahaoztop.focusdeck.R
import tr.omertahaoztop.focusdeck.api.ApiFailure
import tr.omertahaoztop.focusdeck.api.NetworkKind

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
