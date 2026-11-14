package tr.omertahaoztop.focusdeck.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

interface ReminderHost {
    val reminderSync: ReminderSync
    val reminderStore: ReminderStore
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val host = applicationContext as ReminderHost
        return if (host.reminderSync.run()) Result.success() else Result.retry()
    }
}

private val NETWORK = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

fun enqueueReminderSync(context: Context, periodic: Boolean) {
    val wm = WorkManager.getInstance(context)
    if (periodic) {
        val req = PeriodicWorkRequestBuilder<ReminderWorker>(15, TimeUnit.MINUTES)
            .setConstraints(NETWORK)
            .build()
        wm.enqueueUniquePeriodicWork("reminder-sync", ExistingPeriodicWorkPolicy.KEEP, req)
    } else {
        val req = OneTimeWorkRequestBuilder<ReminderWorker>().setConstraints(NETWORK).build()
        wm.enqueueUniqueWork("reminder-sync-now", ExistingWorkPolicy.REPLACE, req)
    }
}
