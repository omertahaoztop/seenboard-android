package tr.omertahaoztop.focusdeck.reminders

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tr.omertahaoztop.focusdeck.api.ApiResult
import tr.omertahaoztop.focusdeck.api.BoxReminder
import tr.omertahaoztop.focusdeck.api.FocusdeckApi
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

interface AlarmScheduler {
    fun schedule(payload: AlarmPayload, atMillis: Long)
    fun cancel(key: String)
}

interface ReminderNotifier {
    fun show(payload: AlarmPayload)
}

internal val reminderMutex = Mutex()

private val LOOKBACK: Duration = Duration.ofHours(12)

class ReminderSync(
    private val connection: suspend () -> Pair<FocusdeckApi, String>?,
    private val store: ReminderStore,
    private val alarms: AlarmScheduler,
    private val notifier: ReminderNotifier,
    private val now: () -> Instant,
) {
    /** True when nothing needs a retry; false when the server call failed. */
    suspend fun run(): Boolean = reminderMutex.withLock { runLocked() }

    private suspend fun runLocked(): Boolean {
        val (api, profile) = connection() ?: return true
        val at = now()
        val since = at.minus(LOOKBACK).atOffset(ZoneOffset.UTC)
        val reminders = when (val res = api.reminders(profile, since)) {
            is ApiResult.Ok -> res.value.reminders
            is ApiResult.Err -> return false
        }
        val state = store.state()
        val plan = planReminders(reminders, state.shown.keys, state.scheduled.keys, at)

        val titles = if (plan.notifyNow.isEmpty() && plan.schedule.isEmpty()) {
            emptyMap()
        } else {
            when (val p = api.profile(profile)) {
                is ApiResult.Ok -> p.value.boxes.associate { it.id to it.title }
                is ApiResult.Err -> emptyMap()
            }
        }
        fun payload(r: BoxReminder) = AlarmPayload(
            key = reminderKey(r),
            boxId = r.boxId,
            boxTitle = titles[r.boxId] ?: r.boxId,
            itemId = r.item.id,
            title = r.item.title,
            at = r.at,
        )

        plan.cancel.forEach(alarms::cancel)
        val scheduled = LinkedHashMap<String, AlarmPayload>()
        for (r in plan.schedule) {
            val p = payload(r)
            alarms.schedule(p, plan.scheduleMillis.getValue(p.key))
            scheduled[p.key] = p
        }
        store.setScheduled(scheduled)
        for (r in plan.notifyNow) {
            val p = payload(r)
            notifier.show(p)
            store.markShown(p.key, at.toEpochMilli())
        }
        return true
    }
}
