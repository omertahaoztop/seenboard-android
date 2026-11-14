package tr.omertahaoztop.seenboard.reminders

import androidx.datastore.core.DataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.omertahaoztop.seenboard.api.*
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

class MemoryDataStore(initial: ReminderState = ReminderState()) : DataStore<ReminderState> {
    private val flow = MutableStateFlow(initial)
    override val data: Flow<ReminderState> = flow
    override suspend fun updateData(transform: suspend (t: ReminderState) -> ReminderState): ReminderState {
        val n = transform(flow.value)
        flow.value = n
        return n
    }
}

class ReminderSyncTest {
    private val now = Instant.parse("2026-11-14T07:00:00Z")
    private val nowOdt = now.atOffset(java.time.ZoneOffset.ofHours(3))

    private class FakeApi(
        val reminders: ApiResult<RemindersResponse>,
        val profile: ApiResult<ProfileView>,
    ) : SeenboardApi {
        var sinceSeen: OffsetDateTime? = null
        var calls = 0
        var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        override suspend fun reminders(p: String, since: OffsetDateTime): ApiResult<RemindersResponse> {
            gate?.await()
            calls++
            sinceSeen = since
            return reminders
        }
        override suspend fun profile(p: String): ApiResult<ProfileView> {
            calls++
            return profile
        }
        override suspend fun profiles() = error("unused")
        override suspend fun items(p: String, box: String) = error("unused")
        override suspend fun action(p: String, box: String, req: ActionRequest) = error("unused")
        override suspend fun drop(p: String, box: String, req: DropRequest, key: String) = error("unused")
        override suspend fun capture(p: String, req: CaptureRequest, key: String) = error("unused")
    }

    private class FakeAlarms : AlarmScheduler, ReminderNotifier {
        val scheduled = mutableListOf<Pair<AlarmPayload, Long>>()
        val cancelled = mutableListOf<String>()
        val shown = mutableListOf<AlarmPayload>()
        override fun schedule(payload: AlarmPayload, atMillis: Long) { scheduled += payload to atMillis }
        override fun cancel(key: String) { cancelled += key }
        override fun show(payload: AlarmPayload) { shown += payload }
    }

    private fun rem(at: OffsetDateTime, id: String, box: String = "b1") =
        BoxReminder(box, at.toString(), Item(id = id, title = "Title $id"))

    private fun profileOk() = ApiResult.Ok(
        ProfileView(
            "p", null,
            listOf(BoxView("b1", "Box One", "x", 0, 0, 1, 1, 60)),
        ),
    )

    private fun sync(api: SeenboardApi?, store: ReminderStore, alarms: FakeAlarms) =
        ReminderSync({ api?.let { it to "p" } }, store, alarms, alarms) { now }

    @Test
    fun appliesPlanAndRecordsShown() = runTest {
        val past = rem(nowOdt.minusMinutes(5), "past")
        val future = rem(nowOdt.plusHours(2), "future")
        val api = FakeApi(ApiResult.Ok(RemindersResponse(listOf(past, future))), profileOk())
        val store = ReminderStore(MemoryDataStore())
        val alarms = FakeAlarms()

        assertTrue(sync(api, store, alarms).run())

        assertEquals(Duration.ofHours(12), Duration.between(api.sinceSeen!!.toInstant(), now))
        assertEquals(listOf("Title past"), alarms.shown.map { it.title })
        assertEquals("Box One", alarms.shown.single().boxTitle)
        assertEquals(listOf(future.item.id), alarms.scheduled.map { it.first.itemId })
        assertEquals(nowOdt.plusHours(2).toInstant().toEpochMilli(), alarms.scheduled.single().second)
        val st = store.state()
        assertEquals(setOf(reminderKey(past)), st.shown.keys)
        assertEquals(now.toEpochMilli(), st.shown[reminderKey(past)])
        assertEquals(setOf(reminderKey(future)), st.scheduled.keys)
    }

    @Test
    fun boxTitleFallsBackToBoxIdWhenProfileFails() = runTest {
        val r = rem(nowOdt.minusMinutes(1), "a", box = "b9")
        val api = FakeApi(
            ApiResult.Ok(RemindersResponse(listOf(r))),
            ApiResult.Err(ApiFailure.Network(NetworkKind.CONNECT, "x")),
        )
        val alarms = FakeAlarms()
        assertTrue(sync(api, ReminderStore(MemoryDataStore()), alarms).run())
        assertEquals("b9", alarms.shown.single().boxTitle)
    }

    @Test
    fun noConnectionDoesNothing() = runTest {
        val alarms = FakeAlarms()
        val store = ReminderStore(MemoryDataStore())
        assertTrue(sync(null, store, alarms).run())
        assertTrue(alarms.shown.isEmpty() && alarms.scheduled.isEmpty() && alarms.cancelled.isEmpty())
        assertEquals(ReminderState(), store.state())
    }

    @Test
    fun errorReturnsFalseAndKeepsAlarms() = runTest {
        val old = AlarmPayload("k", "b1", "B", "i", "T", "2026-11-14T12:00:00+03:00")
        val store = ReminderStore(MemoryDataStore(ReminderState(scheduled = mapOf("k" to old))))
        val api = FakeApi(ApiResult.Err(ApiFailure.Uncertain("x")), profileOk())
        val alarms = FakeAlarms()
        assertFalse(sync(api, store, alarms).run())
        assertTrue(alarms.cancelled.isEmpty())
        assertEquals(mapOf("k" to old), store.state().scheduled)
    }

    @Test
    fun cancelsAlarmsRemovedFromServer() = runTest {
        val old = AlarmPayload("k", "b1", "B", "i", "T", "2026-11-14T12:00:00+03:00")
        val store = ReminderStore(MemoryDataStore(ReminderState(scheduled = mapOf("k" to old))))
        val api = FakeApi(ApiResult.Ok(RemindersResponse(emptyList())), profileOk())
        val alarms = FakeAlarms()
        assertTrue(sync(api, store, alarms).run())
        assertEquals(listOf("k"), alarms.cancelled)
        assertTrue(store.state().scheduled.isEmpty())
    }

    @Test
    fun markShownPrunesOldEntries() = runTest {
        val store = ReminderStore(MemoryDataStore())
        val t0 = 1_000_000_000L
        store.markShown("old", t0)
        store.markShown("new", t0 + Duration.ofHours(49).toMillis())
        assertEquals(setOf("new"), store.state().shown.keys)
    }

    @Test
    fun rearmsAlreadyScheduledKeys() = runTest {
        val future = rem(nowOdt.plusHours(2), "future")
        val p = AlarmPayload(reminderKey(future), "b1", "Box One", "future", "Title future", future.at)
        val store = ReminderStore(MemoryDataStore(ReminderState(scheduled = mapOf(p.key to p))))
        val api = FakeApi(ApiResult.Ok(RemindersResponse(listOf(future))), profileOk())
        val alarms = FakeAlarms()
        assertTrue(sync(api, store, alarms).run())
        assertEquals(listOf(p.key), alarms.scheduled.map { it.first.key })
        assertTrue(alarms.cancelled.isEmpty())
    }

    @Test
    fun overlappingRunsNotifyOnce() = runBlocking {
        val past = rem(nowOdt.minusMinutes(5), "past")
        val api = FakeApi(ApiResult.Ok(RemindersResponse(listOf(past))), profileOk())
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        api.gate = gate
        val store = ReminderStore(MemoryDataStore())
        val alarms = FakeAlarms()
        val s = sync(api, store, alarms)
        val a = async(Dispatchers.Default) { s.run() }
        val b = async(Dispatchers.Default) { s.run() }
        delay(100)
        gate.complete(Unit)
        assertTrue(a.await() && b.await())
        assertEquals(1, alarms.shown.size)
    }
}
