package tr.omertahaoztop.focusdeck.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import tr.omertahaoztop.focusdeck.R
import tr.omertahaoztop.focusdeck.api.ApiFailure
import tr.omertahaoztop.focusdeck.api.ErrorCode
import tr.omertahaoztop.focusdeck.api.NetworkKind

class ErrorTextTest {
    private val all = listOf(
        ApiFailure.Network(NetworkKind.DNS, "") to R.string.error_dns,
        ApiFailure.Network(NetworkKind.CONNECT, "") to R.string.error_connect,
        ApiFailure.Network(NetworkKind.TLS, "") to R.string.error_tls,
        ApiFailure.Uncertain("timeout") to R.string.error_timeout,
        ApiFailure.Server(401, ErrorCode.UNAUTHORIZED, "x") to R.string.error_unauthorized,
        ApiFailure.Server(403, null, "") to R.string.error_forbidden,
        ApiFailure.Server(500, ErrorCode.INTERNAL, "x") to R.string.error_generic,
    )

    @Test
    fun eachCaseMapsToItsOwnResource() {
        all.forEach { (failure, res) -> assertEquals(failure.toString(), res, errorText(failure)) }
        assertEquals(all.size, all.map { errorText(it.first) }.toSet().size)
    }

    @Test
    fun forbiddenWithoutCodeMeansNoAccessFromThisNetwork() {
        assertEquals(R.string.error_forbidden, errorText(ApiFailure.Server(403, null, "")))
        assertNotEquals(R.string.error_generic, errorText(ApiFailure.Server(403, null, "")))
    }
}
