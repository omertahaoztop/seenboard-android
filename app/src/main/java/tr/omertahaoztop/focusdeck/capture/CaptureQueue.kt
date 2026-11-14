package tr.omertahaoztop.focusdeck.capture

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

@Serializable
data class QueuedNote(
    val id: String,
    val text: String,
    val at: String,
    val lang: String,
    val failed: String? = null,
)

class CaptureQueue(private val store: DataStore<List<QueuedNote>>) {
    val notes: Flow<List<QueuedNote>> = store.data

    suspend fun add(text: String, at: OffsetDateTime, lang: String): QueuedNote {
        val note = QueuedNote(
            id = UUID.randomUUID().toString(),
            text = text,
            at = at.truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
            lang = lang,
        )
        store.updateData { it + note }
        return note
    }

    suspend fun remove(id: String) {
        store.updateData { list -> list.filterNot { it.id == id } }
    }

    suspend fun markFailed(id: String, message: String) {
        store.updateData { list -> list.map { if (it.id == id) it.copy(failed = message) else it } }
    }
}

private val QueueJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

private val ListSer = ListSerializer(QueuedNote.serializer())

internal object QueuedNoteListSerializer : Serializer<List<QueuedNote>> {
    override val defaultValue: List<QueuedNote> = emptyList()

    override suspend fun readFrom(input: InputStream): List<QueuedNote> {
        val raw = input.readBytes().decodeToString()
        if (raw.isBlank()) return emptyList()
        return try {
            QueueJson.decodeFromString(ListSer, raw)
        } catch (e: SerializationException) {
            throw CorruptionException("capture queue unreadable", e)
        } catch (e: IllegalArgumentException) {
            throw CorruptionException("capture queue unreadable", e)
        }
    }

    override suspend fun writeTo(t: List<QueuedNote>, output: OutputStream) {
        output.write(QueueJson.encodeToString(ListSer, t).encodeToByteArray())
    }
}

internal fun createCaptureQueueStore(file: File, scope: CoroutineScope): DataStore<List<QueuedNote>> =
    DataStoreFactory.create(
        serializer = QueuedNoteListSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler { _ ->
            if (file.exists()) {
                val backup = File(file.parentFile, "${file.name}.corrupt-${System.currentTimeMillis() / 1000}")
                runCatching { file.copyTo(backup, overwrite = true) }
            }
            emptyList()
        },
        scope = scope,
        produceFile = { file },
    )

private val queueScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

@Volatile
private var queueStore: DataStore<List<QueuedNote>>? = null

fun captureQueueStore(context: Context): DataStore<List<QueuedNote>> =
    queueStore ?: synchronized(QueuedNoteListSerializer) {
        queueStore ?: createCaptureQueueStore(
            File(context.applicationContext.filesDir, "capture-queue.json"),
            queueScope,
        ).also { queueStore = it }
    }
