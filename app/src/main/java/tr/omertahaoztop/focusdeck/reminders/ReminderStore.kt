package tr.omertahaoztop.focusdeck.reminders

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Duration

@Serializable
data class AlarmPayload(
    val key: String,
    val boxId: String,
    val boxTitle: String,
    val itemId: String,
    val title: String,
    val at: String,
)

@Serializable
data class ReminderState(
    val shown: Map<String, Long> = emptyMap(),
    val scheduled: Map<String, AlarmPayload> = emptyMap(),
)

internal val ReminderJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal object ReminderStateSerializer : Serializer<ReminderState> {
    override val defaultValue = ReminderState()

    override suspend fun readFrom(input: InputStream): ReminderState = try {
        ReminderJson.decodeFromString(ReminderState.serializer(), input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("reminder state unreadable", e)
    } catch (e: IllegalArgumentException) {
        throw CorruptionException("reminder state unreadable", e)
    }

    override suspend fun writeTo(t: ReminderState, output: OutputStream) {
        output.write(ReminderJson.encodeToString(ReminderState.serializer(), t).encodeToByteArray())
    }
}

private val SHOWN_RETENTION_MS = Duration.ofHours(48).toMillis()

class ReminderStore(private val store: DataStore<ReminderState>) {
    suspend fun state(): ReminderState = store.data.first()

    suspend fun markShown(key: String, nowMillis: Long) {
        store.updateData { s ->
            val kept = s.shown.filterValues { nowMillis - it <= SHOWN_RETENTION_MS }
            s.copy(shown = kept + (key to nowMillis))
        }
    }

    suspend fun setScheduled(scheduled: Map<String, AlarmPayload>) {
        store.updateData { it.copy(scheduled = scheduled) }
    }
}

@Volatile
private var singleton: DataStore<ReminderState>? = null

fun reminderStateStore(context: Context): DataStore<ReminderState> {
    val appContext = context.applicationContext
    return singleton ?: synchronized(ReminderStateSerializer) {
        singleton ?: DataStoreFactory.create(
            serializer = ReminderStateSerializer,
            corruptionHandler = ReplaceFileCorruptionHandler { ReminderState() },
        ) { File(appContext.filesDir, "reminder-state.json") }.also { singleton = it }
    }
}
