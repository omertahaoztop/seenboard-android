package tr.omertahaoztop.focusdeck.reminders

import tr.omertahaoztop.focusdeck.api.BoxReminder
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

val SCHEDULE_HORIZON: Duration = Duration.ofHours(24)

data class ReminderPlan(
    val notifyNow: List<BoxReminder>,
    val schedule: List<BoxReminder>,
    val cancel: Set<String>,
    val scheduleMillis: Map<String, Long> = emptyMap(),
)

fun reminderKey(r: BoxReminder): String = "${r.boxId}\u0000${r.item.id}\u0000${r.at}"

fun reminderInstant(r: BoxReminder): Instant? = try {
    OffsetDateTime.parse(r.at).toInstant()
} catch (_: DateTimeParseException) {
    null
}

fun planReminders(
    reminders: List<BoxReminder>,
    shown: Set<String>,
    scheduled: Set<String>,
    now: Instant,
): ReminderPlan {
    val horizon = now.plus(SCHEDULE_HORIZON)
    val notifyNow = mutableListOf<BoxReminder>()
    val schedule = mutableListOf<BoxReminder>()
    val scheduleMillis = HashMap<String, Long>()
    for (r in reminders) {
        if (reminderKey(r) in shown) continue
        val at = reminderInstant(r) ?: continue
        when {
            !at.isAfter(now) -> notifyNow += r
            !at.isAfter(horizon) -> {
                schedule += r
                scheduleMillis[reminderKey(r)] = at.toEpochMilli()
            }
        }
    }
    val keep = schedule.mapTo(HashSet()) { reminderKey(it) }
    return ReminderPlan(notifyNow, schedule, scheduled - keep, scheduleMillis)
}
