package tr.omertahaoztop.seenboard.reminders

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.launch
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
import tr.omertahaoztop.seenboard.R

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
    fun notificationUsesTheAppsMonochromeIcon() {
        val app = ApplicationProvider.getApplicationContext<TestReminderApp>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        runBlocking { AlarmReceiver().handle(app, AndroidAlarms.alarmIntent(app, payload)) }

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertEquals(R.drawable.ic_stat_reminder, shadowOf(nm).allNotifications.single().smallIcon.resId)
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

    @Test
    fun handleIsNotBlockedBySyncStuckInFetch() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<TestReminderApp>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val api = object : tr.omertahaoztop.seenboard.api.SeenboardApi {
            override suspend fun reminders(p: String, since: java.time.OffsetDateTime):
                tr.omertahaoztop.seenboard.api.ApiResult<tr.omertahaoztop.seenboard.api.RemindersResponse> {
                gate.await()
                return tr.omertahaoztop.seenboard.api.ApiResult.Ok(
                    tr.omertahaoztop.seenboard.api.RemindersResponse(emptyList()),
                )
            }
            override suspend fun profiles() = error("unused")
            override suspend fun profile(p: String) = error("unused")
            override suspend fun items(p: String, box: String) = error("unused")
            override suspend fun action(p: String, box: String, req: tr.omertahaoztop.seenboard.api.ActionRequest) = error("unused")
            override suspend fun drop(p: String, box: String, req: tr.omertahaoztop.seenboard.api.DropRequest, key: String) = error("unused")
            override suspend fun capture(p: String, req: tr.omertahaoztop.seenboard.api.CaptureRequest, key: String) = error("unused")
        }
        val alarms = AndroidAlarms(app)
        val sync = ReminderSync({ api to "p" }, app.reminderStore, alarms, alarms) { java.time.Instant.now() }
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch { sync.run() }
        kotlinx.coroutines.delay(100)
        kotlinx.coroutines.withTimeout(5_000) {
            AlarmReceiver().handle(app, AndroidAlarms.alarmIntent(app, payload))
        }
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertEquals(1, shadowOf(nm).allNotifications.size)
        assertFalse(job.isCompleted)
        gate.complete(Unit)
        job.join()
    }
}
