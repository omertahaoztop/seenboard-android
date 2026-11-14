package tr.omertahaoztop.focusdeck.reminders

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(application = TestReminderApp::class, sdk = [34])
class AndroidAlarmsTest {
    private val payload = AlarmPayload("b\u0000i\u0000at", "b", "B", "i", "T", "2026-11-14T17:00:00+03:00")
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val shadow get() = shadowOf(ctx.getSystemService(AlarmManager::class.java))

    @Test
    fun scheduleThenCancelLeavesNothing() {
        val alarms = AndroidAlarms(ctx)
        alarms.schedule(payload, 1_000L)
        assertEquals(1, shadow.scheduledAlarms.size)
        alarms.cancel(payload.key)
        assertTrue(shadow.scheduledAlarms.isEmpty())
    }

    @Test
    fun exactWhenPermitted() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        AndroidAlarms(ctx).schedule(payload, 1_000L)
        assertEquals(ShadowAlarmManager.WINDOW_EXACT, shadow.scheduledAlarms.single().windowLengthMs)
    }

    @Test
    fun inexactWhenExactNotPermitted() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        AndroidAlarms(ctx).schedule(payload, 1_000L)
        val a = shadow.scheduledAlarms.single()
        assertTrue(a.windowLengthMs != ShadowAlarmManager.WINDOW_EXACT)
        assertTrue(a.isAllowWhileIdle)
    }

    @Test
    @Config(sdk = [30])
    fun exactBeforeApi31() {
        AndroidAlarms(ctx).schedule(payload, 1_000L)
        assertEquals(ShadowAlarmManager.WINDOW_EXACT, shadow.scheduledAlarms.single().windowLengthMs)
    }

    @Test
    fun cancelOneKeyKeepsTheOther() {
        val other = payload.copy(key = "b\u0000j\u0000at", itemId = "j")
        val alarms = AndroidAlarms(ctx)
        alarms.schedule(payload, 1_000L)
        alarms.schedule(other, 2_000L)
        assertEquals(2, shadow.scheduledAlarms.size)
        alarms.cancel(payload.key)
        assertEquals(1, shadow.scheduledAlarms.size)
        assertEquals(2_000L, shadow.scheduledAlarms.single().triggerAtMs)
    }
}
