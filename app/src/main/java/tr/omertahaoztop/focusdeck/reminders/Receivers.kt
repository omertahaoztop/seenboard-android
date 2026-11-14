package tr.omertahaoztop.focusdeck.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException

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
        val host = context.applicationContext as ReminderHost
        AndroidAlarms(context).show(payload)
        host.reminderStore.markShown(payload.key, System.currentTimeMillis())
    }
}

class SyncTriggerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            -> {
                enqueueReminderSync(context, periodic = true)
                enqueueReminderSync(context, periodic = false)
            }
        }
    }
}
