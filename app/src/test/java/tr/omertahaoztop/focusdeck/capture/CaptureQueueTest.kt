package tr.omertahaoztop.focusdeck.capture

import androidx.datastore.core.DataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.OffsetDateTime

class CaptureQueueTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun open(file: File, job: Job): DataStore<List<QueuedNote>> =
        createCaptureQueueStore(file, CoroutineScope(job))

    @Test
    fun survivesReopen() = runBlocking {
        val file = File(tmp.root, "capture-queue.json")
        val job1 = Job()
        val added = CaptureQueue(open(file, job1)).add("buy milk", OffsetDateTime.parse("2026-11-14T10:00:00+03:00"), "en")
        job1.cancel()
        val read = CaptureQueue(open(file, Job())).notes.first()
        assertEquals(listOf(added), read)
    }

    @Test
    fun atKeepsDeviceOffset() = runBlocking {
        val q = CaptureQueue(open(File(tmp.root, "q.json"), Job()))
        val n = q.add("x", OffsetDateTime.parse("2026-11-14T10:00:00.123456+03:00"), "tr")
        assertTrue(n.at, n.at.endsWith("+03:00"))
        assertEquals("2026-11-14T10:00:00+03:00", n.at)
    }

    @Test
    fun removeAndMarkFailed() = runBlocking {
        val q = CaptureQueue(open(File(tmp.root, "q.json"), Job()))
        val a = q.add("a", OffsetDateTime.now(), "en")
        val b = q.add("b", OffsetDateTime.now(), "en")
        q.markFailed(a.id, "nope")
        q.remove(b.id)
        assertEquals(listOf(a.copy(failed = "nope")), q.notes.first())
    }

    @Test
    fun unknownFieldsAreIgnored() = runBlocking {
        val file = File(tmp.root, "q.json")
        file.writeText("""[{"id":"1","text":"t","at":"2026-11-14T10:00:00Z","lang":"en","future":42}]""")
        assertEquals(listOf(QueuedNote("1", "t", "2026-11-14T10:00:00Z", "en")), CaptureQueue(open(file, Job())).notes.first())
    }

    @Test
    fun corruptFileIsPreservedThenEmpty() = runBlocking {
        val file = File(tmp.root, "q.json")
        file.writeText("{not json")
        assertEquals(emptyList<QueuedNote>(), CaptureQueue(open(file, Job())).notes.first())
        val backups = tmp.root.listFiles { f -> f.name.startsWith("q.json.corrupt-") }.orEmpty()
        assertEquals(1, backups.size)
        assertEquals("{not json", backups[0].readText())
    }
}
