package tr.omertahaoztop.focusdeck.reminders

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.TimeZone

class TestReminderApp : Application(), ReminderHost {
    override val reminderStore = ReminderStore(MemoryDataStore())
    override val reminderSync: ReminderSync
        get() = error("not used")
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestReminderApp::class, sdk = [34])
class AlarmReceiverTest {
    private val savedZone = TimeZone.getDefault()

    @Before
    fun zone() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/Istanbul"))

    @After
    fun restore() = TimeZone.setDefault(savedZone)

    private val payload = AlarmPayload(
        key = "b1\u0000i1\u00002026-11-14T17:00:00+03:00",
        boxId = "b1",
        boxTitle = "Inbox",
        itemId = "i1",
        title = "Pay rent",
        at = "2026-11-14T17:00:00+03:00",
    )

    @Test
    fun broadcastShowsNotificationAndMarksShown() {
        val app = ApplicationProvider.getApplicationContext<TestReminderApp>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        runBlocking { AlarmReceiver().handle(app, AndroidAlarms.alarmIntent(app, payload)) }

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = shadowOf(nm).allNotifications.single()
        assertEquals("Pay rent", n.extras.getString("android.title"))
        val text = n.extras.getCharSequence("android.text").toString()
        assertEquals("Inbox · 17:00", text)
        assertFalse(text.contains("http"))
        val state = runBlocking { app.reminderStore.state() }
        assertTrue(state.shown.containsKey(payload.key))
    }

    @Test
    fun withoutPermissionNothingShown() {
        val app = ApplicationProvider.getApplicationContext<TestReminderApp>()
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { AlarmReceiver().handle(app, AndroidAlarms.alarmIntent(app, payload)) }
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue(shadowOf(nm).allNotifications.isEmpty())
        assertTrue(runBlocking { app.reminderStore.state() }.shown.containsKey(payload.key))
    }

    @Test
    fun alreadyShownKeyShowsNothing() {
        val app = ApplicationProvider.getApplicationContext<TestReminderApp>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { app.reminderStore.markShown(payload.key, System.currentTimeMillis()) }
        runBlocking { AlarmReceiver().handle(app, AndroidAlarms.alarmIntent(app, payload)) }
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue(shadowOf(nm).allNotifications.isEmpty())
    }

    @Test
    fun rearmSchedulesOnlyFuturePayloads() {
        val now = java.time.Instant.parse("2026-11-14T10:00:00Z")
        fun p(id: String, at: String) = AlarmPayload("k$id", "b", "B", id, "T", at)
        val future = p("f", "2026-11-14T15:00:00+03:00")
        val past = p("p", "2026-11-14T12:00:00+03:00")
        val store = ReminderStore(
            MemoryDataStore(ReminderState(scheduled = mapOf(future.key to future, past.key to past))),
        )
        val got = mutableListOf<Pair<String, Long>>()
        val alarms = object : AlarmScheduler {
            override fun schedule(payload: AlarmPayload, atMillis: Long) { got += payload.key to atMillis }
            override fun cancel(key: String) {}
        }
        runBlocking { rearmScheduled(store, alarms, now) }
        assertEquals(listOf("kf" to java.time.Instant.parse("2026-11-14T12:00:00Z").toEpochMilli()), got)
    }

    @Test
    fun garbageIntentIsIgnored() {
        val app = ApplicationProvider.getApplicationContext<TestReminderApp>()
        runBlocking { AlarmReceiver().handle(app, Intent()) }
        assertTrue(runBlocking { app.reminderStore.state() }.shown.isEmpty())
    }
}
