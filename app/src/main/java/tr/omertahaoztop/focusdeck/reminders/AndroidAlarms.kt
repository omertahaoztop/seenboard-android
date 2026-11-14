package tr.omertahaoztop.focusdeck.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import tr.omertahaoztop.focusdeck.MainActivity
import tr.omertahaoztop.focusdeck.R
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

const val EXTRA_BOX = "box"
const val EXTRA_ITEM = "item"

class AndroidAlarms(private val context: Context) : AlarmScheduler, ReminderNotifier {

    override fun schedule(payload: AlarmPayload, atMillis: Long) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = pendingIntent(alarmIntent(context, payload))
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        try {
            if (exact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
            }
        } catch (_: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        }
    }

    override fun cancel(key: String) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, AlarmReceiver::class.java).setData(keyUri(key))
        manager.cancel(pendingIntent(intent))
    }

    override fun show(payload: AlarmPayload) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.reminders_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        val open = Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_BOX, payload.boxId)
            .putExtra(EXTRA_ITEM, payload.itemId)
            .setData(keyUri(payload.key))
        val tap = PendingIntent.getActivity(
            context,
            0,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(payload.title)
            .setContentText("${payload.boxTitle} · ${localTime(payload.at)}")
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        nm.notify(payload.key, 0, notification)
    }

    private fun pendingIntent(intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun localTime(at: String): String = try {
        OffsetDateTime.parse(at).atZoneSameInstant(ZoneId.systemDefault()).format(TIME_FORMAT)
    } catch (_: DateTimeParseException) {
        ""
    }

    companion object {
        const val CHANNEL_ID = "reminders"
        const val EXTRA_PAYLOAD = "payload"
        private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")

        internal fun keyUri(key: String): Uri = Uri.parse("focusdeck://reminder/" + Uri.encode(key))

        fun alarmIntent(context: Context, payload: AlarmPayload): Intent =
            Intent(context, AlarmReceiver::class.java)
                .setData(keyUri(payload.key))
                .putExtra(EXTRA_PAYLOAD, ReminderJson.encodeToString(AlarmPayload.serializer(), payload))
    }
}
