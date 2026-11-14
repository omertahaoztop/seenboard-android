package tr.omertahaoztop.seenboard.reminders

import androidx.datastore.core.CorruptionException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream

class ReminderStoreTest {
    private fun read(text: String) = runBlocking {
        ReminderStateSerializer.readFrom(text.byteInputStream())
    }

    @Test
    fun unknownFieldsAreIgnored() {
        assertEquals(ReminderState(shown = mapOf("k" to 1L)), read("""{"shown":{"k":1},"scheduled":{},"future":true}"""))
    }

    @Test
    fun emptyObjectIsEmptyState() = assertEquals(ReminderState(), read("{}"))

    @Test
    fun garbageAndEmptyStreamAreCorruption() {
        for (bad in listOf("not json {", "")) {
            try {
                read(bad)
                fail("expected CorruptionException for '$bad'")
            } catch (_: CorruptionException) {
            }
        }
    }

    @Test
    fun roundTripKeepsNulKeyAndWritesStableNames() {
        val key = "b1\u0000i1\u00002026-11-14T17:00:00+03:00"
        val payload = AlarmPayload(key, "b1", "Inbox", "i1", "T", "2026-11-14T17:00:00+03:00")
        val state = ReminderState(mapOf(key to 5L), mapOf(key to payload))
        val out = ByteArrayOutputStream()
        runBlocking { ReminderStateSerializer.writeTo(state, out) }
        val text = out.toString(Charsets.UTF_8)
        for (name in listOf("shown", "scheduled", "key", "boxId", "boxTitle", "itemId", "title", "at")) {
            assertTrue(name, text.contains("\"$name\""))
        }
        assertEquals(state, read(text))
    }
}
