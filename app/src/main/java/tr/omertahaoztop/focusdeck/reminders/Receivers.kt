package tr.omertahaoztop.focusdeck.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.time.Instant

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            try {
                handle(app, intent)
            } finally {
                pending?.finish()
            }
        }
    }

    internal suspend fun handle(context: Context, intent: Intent) {
        val raw = intent.getStringExtra(AndroidAlarms.EXTRA_PAYLOAD) ?: return
        val payload = try {
            ReminderJson.decodeFromString(AlarmPayload.serializer(), raw)
        } catch (_: SerializationException) {
            return
        } catch (_: IllegalArgumentException) {
            return
        }
        val store = (context.applicationContext as ReminderHost).reminderStore
        reminderMutex.withLock {
            if (payload.key in store.state().shown) return
            AndroidAlarms(context).show(payload)
            try {
                store.markShown(payload.key, System.currentTimeMillis())
            } catch (_: IOException) {
            }
        }
    }
}

class SyncTriggerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            -> {
                val pending = goAsync()
                val app = context.applicationContext
                CoroutineScope(Dispatchers.Default).launch {
                    try {
                        val host = app as ReminderHost
                        rearmScheduled(host.reminderStore, AndroidAlarms(app), Instant.now())
                        enqueueReminderSync(app, periodic = false)
                    } finally {
                        pending?.finish()
                    }
                }
            }
        }
    }
}

internal suspend fun rearmScheduled(store: ReminderStore, alarms: AlarmScheduler, now: Instant) {
    val state = store.state()
    for (payload in state.scheduled.values) {
        if (payload.key in state.shown) continue
        val at = try {
            java.time.OffsetDateTime.parse(payload.at).toInstant()
        } catch (_: java.time.format.DateTimeParseException) {
            continue
        }
        if (at.isAfter(now)) alarms.schedule(payload, at.toEpochMilli())
    }
}
