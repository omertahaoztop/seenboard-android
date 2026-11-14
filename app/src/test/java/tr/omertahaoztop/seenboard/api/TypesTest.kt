package tr.omertahaoztop.seenboard.api

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class TypesTest {
    @Test fun itemRoundTripKeepsEveryField() {
        val src = """{"id":"i1","title":"T","subtitle":"s","url":"https://x/y","due":"2026-11-14T17:00:00+03:00",
            "overdue":true,"source":{"plugin":"p","id":"1"},"description":"d","labels":["a","b"],"from":"f",
            "links":[{"label":"l","url":"https://z"}]}"""
        val item = ApiJson.decodeFromString<Item>(src)
        assertEquals(Json.parseToJsonElement(src), Json.parseToJsonElement(ApiJson.encodeToString(item)))
    }

    @Test fun unknownFieldsAreIgnored() {
        val src = """{"name":"p","capture_into":"inbox","capture_refs":["a"],"capture_words":{"x":1},
            "plan_into":"plan","boxes":[]}"""
        val p = ApiJson.decodeFromString<ProfileView>(src)
        assertEquals("inbox", p.captureInto)
    }
}
