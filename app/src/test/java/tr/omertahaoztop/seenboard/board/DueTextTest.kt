package tr.omertahaoztop.seenboard.board

import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class DueTextTest {
    private val now = ZonedDateTime.parse("2026-11-14T10:00+03:00[Europe/Istanbul]")
    private val tr = Locale.forLanguageTag("tr")

    @Test
    fun turkish() {
        assertEquals("bug\u00fcn 17:00", shortDue("2026-11-14T17:00:00+03:00", now, tr))
        assertEquals("yar\u0131n", shortDue("2026-11-15T09:00:00+03:00", now, tr))
        assertEquals("12 Kas", shortDue("2026-11-12", now, tr))
    }

    @Test
    fun english() {
        assertEquals("today 17:00", shortDue("2026-11-14T17:00:00+03:00", now, Locale.ENGLISH))
        assertEquals("tomorrow", shortDue("2026-11-15T09:00:00+03:00", now, Locale.ENGLISH))
        assertEquals("Nov 12", shortDue("2026-11-12", now, Locale.ENGLISH))
    }

    @Test
    fun utcOffsetConvertedToLocal() {
        assertEquals("bug\u00fcn 17:00", shortDue("2026-11-14T14:00:00+00:00", now, tr))
        assertEquals("yar\u0131n", shortDue("2026-11-14T22:00:00+00:00", now, tr))
    }
}
