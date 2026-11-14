package tr.omertahaoztop.seenboard.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.omertahaoztop.seenboard.api.BoxReminder
import tr.omertahaoztop.seenboard.api.Item
import java.time.Duration
import java.time.OffsetDateTime

class ReminderPlanTest {
    private val nowOdt = OffsetDateTime.parse("2026-11-14T10:00:00+03:00")
    private val now = nowOdt.toInstant()

    private fun rem(at: String, id: String = "i1", box: String = "b1") =
        BoxReminder(box, at, Item(id = id, title = "T $id"))

    private fun at(d: Duration) = nowOdt.plus(d).toString()

    @Test
    fun pastUnshownNotifiesNow() {
        val r = rem(at(Duration.ofMinutes(-5)))
        val plan = planReminders(listOf(r), emptySet(), emptySet(), now)
        assertEquals(listOf(r), plan.notifyNow)
        assertTrue(plan.schedule.isEmpty())
    }

    @Test
    fun shownIsInNoList() {
        val past = rem(at(Duration.ofMinutes(-5)), "p")
        val future = rem(at(Duration.ofHours(1)), "f")
        val shown = setOf(reminderKey(past), reminderKey(future))
        val plan = planReminders(listOf(past, future), shown, emptySet(), now)
        assertTrue(plan.notifyNow.isEmpty())
        assertTrue(plan.schedule.isEmpty())
    }

    @Test
    fun within24hIsScheduled() {
        val r = rem(at(Duration.ofHours(23)))
        val plan = planReminders(listOf(r), emptySet(), emptySet(), now)
        assertEquals(listOf(r), plan.schedule)
        assertTrue(plan.notifyNow.isEmpty())
    }

    @Test
    fun beyond24hIsIgnored() {
        val r = rem(at(Duration.ofHours(25)))
        val plan = planReminders(listOf(r), emptySet(), emptySet(), now)
        assertTrue(plan.schedule.isEmpty())
        assertTrue(plan.notifyNow.isEmpty())
    }

    @Test
    fun scheduledMissingFromResponseIsCancelled() {
        val r = rem(at(Duration.ofHours(1)))
        val gone = "b1\u0000gone\u00002026-11-14T12:00:00+03:00"
        val plan = planReminders(listOf(r), emptySet(), setOf(reminderKey(r), gone), now)
        assertEquals(setOf(gone), plan.cancel)
    }

    @Test
    fun scheduledThatIsNowDueIsCancelled() {
        val r = rem(at(Duration.ofMinutes(-1)))
        val plan = planReminders(listOf(r), emptySet(), setOf(reminderKey(r)), now)
        assertEquals(listOf(r), plan.notifyNow)
        assertEquals(setOf(reminderKey(r)), plan.cancel)
    }

    @Test
    fun offsetsCompareAsInstants() {
        val past = rem("2026-11-14T06:59:00+00:00", "p")
        val future = rem("2026-11-14T07:01:00+00:00", "f")
        val plan = planReminders(listOf(past, future), emptySet(), emptySet(), now)
        assertEquals(listOf(past), plan.notifyNow)
        assertEquals(listOf(future), plan.schedule)
    }

    @Test
    fun keyUsesServerTextVerbatim() {
        val r = rem("2026-11-14T06:59:00+00:00", "x", "box")
        assertEquals("box\u0000x\u00002026-11-14T06:59:00+00:00", reminderKey(r))
    }

    @Test
    fun unparseableAtIsSkipped() {
        val plan = planReminders(listOf(rem("garbage")), emptySet(), emptySet(), now)
        assertTrue(plan.notifyNow.isEmpty() && plan.schedule.isEmpty())
    }
}
