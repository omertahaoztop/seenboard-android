package tr.omertahaoztop.seenboard.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUrlTest {
    private fun problem(input: String, local: Boolean): UrlProblem? =
        (parseServerUrl(input, local).exceptionOrNull() as? UrlProblemException)?.problem

    @Test fun httpsAccepted() {
        assertTrue(parseServerUrl("https://seenboard.omertahaoztop.tr/", false).isSuccess)
    }

    @Test fun remoteHttpRejectedInBothModes() {
        assertEquals(UrlProblem.HTTP_NOT_ALLOWED, problem("http://seenboard.omertahaoztop.tr", false))
        assertEquals(UrlProblem.HTTP_NOT_ALLOWED, problem("http://seenboard.omertahaoztop.tr", true))
    }

    @Test fun localHttpOnlyWhenAllowed() {
        for (u in listOf("http://10.0.2.2:8740", "http://[::1]:8740", "http://localhost:8740", "http://127.0.0.1:8740")) {
            assertTrue(u, parseServerUrl(u, true).isSuccess)
            assertEquals(u, UrlProblem.HTTP_NOT_ALLOWED, problem(u, false))
        }
    }

    @Test fun garbageIsNotAUrl() {
        assertEquals(UrlProblem.NOT_A_URL, problem("deck", true))
    }

    @Test fun whitespaceIsTrimmed() {
        assertEquals("https://seenboard.omertahaoztop.tr/", parseServerUrl("  https://seenboard.omertahaoztop.tr/ \n", false).getOrThrow().toString())
    }

    @Test fun decoyHostsRejectedEvenWhenLocalAllowed() {
        for (u in listOf("http://localhost.evil.tr", "http://10.0.2.20", "http://localhost@evil.tr")) {
            assertEquals(u, UrlProblem.HTTP_NOT_ALLOWED, problem(u, true))
        }
    }
}
