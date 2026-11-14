package tr.omertahaoztop.seenboard

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import tr.omertahaoztop.seenboard.api.HttpSeenboardApi

class ApiCacheTest {
    private val url = "https://deck.example/".toHttpUrl()
    private var made = 0
    private val cache = ApiCache { u, t ->
        made++
        HttpSeenboardApi(u, t)
    }

    @Test fun sameConnectionReusesTheInstance() {
        assertSame(cache.get(url, "t1"), cache.get(url, "t1"))
        assertEquals(1, made)
    }

    @Test fun changedTokenMakesANewInstance() {
        assertNotSame(cache.get(url, "t1"), cache.get(url, "t2"))
    }

    @Test fun changedUrlMakesANewInstance() {
        assertNotSame(cache.get(url, "t1"), cache.get("https://other.example/".toHttpUrl(), "t1"))
    }
}
