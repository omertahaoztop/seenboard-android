package tr.omertahaoztop.seenboard.board

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import java.time.OffsetDateTime
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonPrimitive
import tr.omertahaoztop.seenboard.api.*

private fun box(id: String, plugin: String = "p", refresh: Long = 60, accepts: Boolean = true, describe: Boolean = true) =
    BoxView(id, "Box $id", plugin, 0, 0, 1, 1, refresh, if (describe) Describe(listOf("done"), accepts, false) else null)

private fun item(id: String) = Item(id, "Item $id")

private class FakeApi : SeenboardApi {
    var boxes: List<BoxView> = emptyList()
    val itemsByBox = mutableMapOf<String, List<Item>>()
    val itemCalls = mutableListOf<String>()
    val actions = mutableListOf<Pair<String, ActionRequest>>()
    val drops = mutableListOf<Triple<String, DropRequest, String>>()
    var gateNext: CompletableDeferred<Unit>? = null
    var itemsResult: ((String) -> ApiResult<ItemsResponse>)? = null
    var actionResult: () -> ApiResult<ActionResponse> = { ApiResult.Ok(ActionResponse()) }
    var dropResult: () -> ApiResult<DropResponse> = { ApiResult.Ok(DropResponse(Item("n", "n"))) }
    var profileResult: (() -> ApiResult<ProfileView>)? = null
    var profileCalls = 0

    override suspend fun profiles() = error("unused")
    override suspend fun profile(p: String): ApiResult<ProfileView> {
        profileCalls++
        return profileResult?.invoke() ?: ApiResult.Ok(ProfileView(p, null, boxes))
    }
    override suspend fun items(p: String, box: String): ApiResult<ItemsResponse> {
        itemCalls += box
        val result = itemsResult?.invoke(box) ?: ApiResult.Ok(ItemsResponse(itemsByBox[box].orEmpty(), "t"))
        gateNext?.let { gate ->
            gateNext = null
            gate.await()
        }
        return result
    }
    override suspend fun action(p: String, box: String, req: ActionRequest): ApiResult<ActionResponse> {
        actions += box to req
        return actionResult()
    }
    override suspend fun drop(p: String, box: String, req: DropRequest, key: String): ApiResult<DropResponse> {
        drops += Triple(box, req, key)
        return dropResult()
    }
    override suspend fun capture(p: String, req: CaptureRequest, key: String) = error("unused")
    override suspend fun reminders(p: String, since: OffsetDateTime) = error("unused")
}

@OptIn(ExperimentalCoroutinesApi::class)
class BoardViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val api = FakeApi()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val created = mutableListOf<BoardViewModel>()

    private fun scenario(block: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        try {
            block()
        } finally {
            created.forEach { it.stop() }
        }
    }

    private fun TestScope.vm(): BoardViewModel =
        BoardViewModel(api, "work") { testScheduler.currentTime }.also { created += it }

    private fun TestScope.started(): BoardViewModel {
        val vm = vm()
        vm.start()
        runCurrent()
        return vm
    }

    private fun BoardViewModel.visible(boxId: String) =
        state.value.boxes.getValue(boxId).let { b -> b.items.filter { it.id !in b.hidden }.map { it.id } }

    private fun oneBox() {
        api.boxes = listOf(box("a"))
        api.itemsByBox["a"] = listOf(item("x"), item("y"))
    }

    private fun otherApi(vararg ids: String) = FakeApi().apply {
        boxes = ids.map { box(it, refresh = 5) }
        ids.forEach { itemsByBox[it] = listOf(item("$it-new")) }
    }

    @Test fun doneWaitsForUndoWindow() = scenario {
        oneBox()
        val vm = started()
        vm.requestDone("a", "x")
        advanceTimeBy(4_999)
        assertTrue(api.actions.isEmpty())
        assertEquals(listOf("y"), vm.visible("a"))
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("a" to ActionRequest("x", "done")), api.actions)
    }

    @Test fun undoSendsNothing() = scenario {
        oneBox()
        val vm = started()
        vm.requestDone("a", "x")
        vm.undoDone()
        advanceTimeBy(10_000)
        assertTrue(api.actions.isEmpty())
        assertEquals(listOf("x", "y"), vm.visible("a"))
        assertNull(vm.state.value.pendingDone)
    }

    @Test fun stopFlushesPendingDone() = scenario {
        oneBox()
        val vm = started()
        vm.requestDone("a", "x")
        vm.stop()
        runCurrent()
        assertEquals(1, api.actions.size)
        advanceTimeBy(10_000)
        assertEquals(1, api.actions.size)
    }

    @Test fun stopWithoutFlushKeepsTheUndoWindow() = scenario {
        oneBox()
        val vm = started()
        vm.requestDone("a", "x")
        vm.stop(flush = false)
        runCurrent()
        assertTrue(api.actions.isEmpty())
        assertNotNull(vm.state.value.pendingDone)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(1, api.actions.size)
    }

    @Test fun clearingFlushesPendingDone() = scenario {
        oneBox()
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = vm() as T
        }
        val vm = ViewModelProvider(store, factory)[BoardViewModel::class.java]
        vm.start()
        runCurrent()
        vm.requestDone("a", "x")
        store.clear()
        runCurrent()
        assertEquals(1, api.actions.size)
        advanceTimeBy(10_000)
        assertEquals(1, api.actions.size)
    }

    @Test fun secondDoneFlushesFirst() = scenario {
        oneBox()
        val vm = started()
        vm.requestDone("a", "x")
        advanceTimeBy(1_000)
        vm.requestDone("a", "y")
        runCurrent()
        assertEquals(listOf("x"), api.actions.map { it.second.item })
        assertEquals("y", vm.state.value.pendingDone?.item?.id)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(listOf("x", "y"), api.actions.map { it.second.item })
    }

    @Test fun failedDoneRestoresItem() = scenario {
        oneBox()
        api.actionResult = { ApiResult.Err(ApiFailure.Server(502, ErrorCode.PLUGIN, "x")) }
        val vm = started()
        vm.requestDone("a", "x")
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(listOf("x", "y"), vm.visible("a"))
        assertEquals(BoardMessage.DoneFailed("Item x", ApiFailure.Server(502, ErrorCode.PLUGIN, "x")), vm.state.value.message)
        assertEquals(1, api.actions.size)
    }

    @Test fun uncertainDoneWhenGone() = scenario {
        oneBox()
        api.actionResult = { ApiResult.Err(ApiFailure.Uncertain("t")) }
        val vm = started()
        vm.requestDone("a", "x")
        api.itemsByBox["a"] = listOf(item("y"))
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(BoardMessage.Done("Item x"), vm.state.value.message)
        assertEquals(listOf("y"), vm.visible("a"))
        assertEquals(1, api.actions.size)
    }

    @Test fun uncertainDoneStillThere() = scenario {
        oneBox()
        api.actionResult = { ApiResult.Err(ApiFailure.Uncertain("t")) }
        val vm = started()
        vm.requestDone("a", "x")
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(BoardMessage.DoneUncertain("Item x"), vm.state.value.message)
        assertEquals(listOf("x", "y"), vm.visible("a"))
        assertEquals(1, api.actions.size)
    }

    @Test fun uncertainDoneWithFailedRelistIsUnconfirmed() = scenario {
        oneBox()
        api.actionResult = { ApiResult.Err(ApiFailure.Uncertain("t")) }
        val vm = started()
        vm.requestDone("a", "x")
        api.itemsResult = { ApiResult.Err(ApiFailure.Network(NetworkKind.CONNECT, "down")) }
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(BoardMessage.DoneUnconfirmed("Item x"), vm.state.value.message)
        assertEquals(listOf("x", "y"), vm.visible("a"))
    }

    @Test fun doneRelistsSamePluginBoxes() = scenario {
        api.boxes = listOf(box("a", "p"), box("b", "p"), box("c", "q"))
        api.itemsByBox["a"] = listOf(item("x"))
        val vm = started()
        api.itemCalls.clear()
        vm.requestDone("a", "x")
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(setOf("a", "b"), api.itemCalls.toSet())
        assertFalse("c" in api.itemCalls)
    }

    @Test fun zeroRefreshPollsEveryFiveSeconds() = scenario {
        api.boxes = listOf(box("fast", refresh = 0), box("slow", refresh = 60))
        val vm = vm()
        vm.start()
        advanceTimeBy(20_000)
        runCurrent()
        assertEquals(5, api.itemCalls.count { it == "fast" })
        assertEquals(1, api.itemCalls.count { it == "slow" })
        vm.stop()
    }

    @Test fun stopHaltsPolling() = scenario {
        api.boxes = listOf(box("a", refresh = 0))
        val vm = started()
        vm.stop()
        val before = api.itemCalls.size
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(before, api.itemCalls.size)
    }

    @Test fun restartingDoesNotDoublePoll() = scenario {
        api.boxes = listOf(box("a", refresh = 0))
        val vm = started()
        vm.stop()
        vm.start()
        api.itemCalls.clear()
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(3, api.itemCalls.size)
        vm.stop()
    }

    @Test fun failedListKeepsStaleItemsAndCarriesTheFailure() = scenario {
        oneBox()
        val vm = started()
        val down = ApiFailure.Network(NetworkKind.CONNECT, "down")
        api.itemsResult = { ApiResult.Err(down) }
        vm.refreshBox("a")
        runCurrent()
        val failed = vm.state.value.boxes.getValue("a")
        assertEquals(2, failed.items.size)
        assertTrue(failed.stale)
        assertEquals(down, failed.failure)
        assertNull(failed.error)
        api.itemsResult = null
        vm.refreshBox("a")
        runCurrent()
        val ok = vm.state.value.boxes.getValue("a")
        assertFalse(ok.stale)
        assertNull(ok.failure)
        vm.stop()
    }

    @Test fun duplicateItemIdsAreDropped() = scenario {
        api.boxes = listOf(box("a"))
        api.itemsByBox["a"] = listOf(item("x"), item("x"), item("y"))
        val vm = started()
        assertEquals(listOf("x", "y"), vm.visible("a"))
        vm.stop()
    }

    @Test fun boxErrorFollowsTheLatestProfile() = scenario {
        api.boxes = listOf(box("a", describe = false).copy(error = "boom"))
        val vm = started()
        assertEquals("boom", vm.state.value.boxes.getValue("a").error)
        api.boxes = listOf(box("a"))
        vm.refreshAll()
        runCurrent()
        assertNull(vm.state.value.boxes.getValue("a").error)
        api.boxes = listOf(box("a", describe = false).copy(error = "gone"))
        vm.refreshAll()
        runCurrent()
        assertEquals("gone", vm.state.value.boxes.getValue("a").error)
        vm.stop()
    }

    @Test fun describeNullBoxIsNotPolled() = scenario {
        api.boxes = listOf(box("a", describe = false))
        val vm = started()
        advanceTimeBy(30_000)
        runCurrent()
        assertTrue(api.itemCalls.isEmpty())
        vm.stop()
    }

    @Test fun dropSendsSourceAndKey() = scenario {
        api.boxes = listOf(box("a", "pa"), box("b", "pb"))
        api.itemsByBox["a"] = listOf(item("x"))
        val vm = started()
        api.itemCalls.clear()
        vm.drop("a", "x", "b")
        runCurrent()
        val (toBox, req, key) = api.drops.single()
        assertEquals("b", toBox)
        assertEquals(DropRequest(item("x"), Source("pa", "x")), req)
        assertTrue(key.isNotEmpty())
        assertTrue(api.itemCalls.containsAll(listOf("a", "b")))
        vm.stop()
    }

    @Test fun dropRetryReusesKey() = scenario {
        api.boxes = listOf(box("a", "pa"), box("b", "pb"))
        api.itemsByBox["a"] = listOf(item("x"))
        api.dropResult = { ApiResult.Err(ApiFailure.Uncertain("t")) }
        val vm = started()
        vm.drop("a", "x", "b")
        runCurrent()
        val retry = (vm.state.value.message as BoardMessage.ActionFailed).retry
        assertNotNull(retry)
        api.dropResult = { ApiResult.Ok(DropResponse(item("x"))) }
        retry!!()
        runCurrent()
        assertEquals(2, api.drops.size)
        assertEquals(api.drops[0].third, api.drops[1].third)
        vm.stop()
    }

    @Test fun dropOnNonAcceptingBoxSendsNothing() = scenario {
        api.boxes = listOf(box("a"), box("b", accepts = false))
        api.itemsByBox["a"] = listOf(item("x"))
        val vm = started()
        vm.drop("a", "x", "b")
        runCurrent()
        assertTrue(api.drops.isEmpty())
        assertEquals(BoardMessage.DropRejected("Box b"), vm.state.value.message)
        vm.stop()
    }

    @Test fun reorderIsNotRetried() = scenario {
        oneBox()
        api.actionResult = { ApiResult.Err(ApiFailure.Uncertain("t")) }
        val vm = started()
        api.itemCalls.clear()
        vm.reorder("a", "x", 1)
        runCurrent()
        assertEquals(1, api.actions.size)
        assertEquals(JsonPrimitive(1), api.actions[0].second.args["position"])
        assertEquals("reorder", api.actions[0].second.action)
        assertEquals(listOf("a"), api.itemCalls)
        vm.stop()
    }

    @Test fun unauthorizedEmitsAuthLostOnce() = scenario {
        api.boxes = listOf(box("a", refresh = 0), box("b", refresh = 0))
        val vm = started()
        api.itemsResult = { ApiResult.Err(ApiFailure.Server(401, ErrorCode.UNAUTHORIZED, "no")) }
        var count = 0
        backgroundScope.launch(dispatcher) { vm.authLost.collect { count++ } }
        runCurrent()
        vm.refreshBox("a")
        vm.refreshBox("b")
        runCurrent()
        assertEquals(1, count)
        val calls = api.itemCalls.size
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(calls, api.itemCalls.size)
        assertEquals(1, count)
    }

    @Test fun authLostSurvivesLateCollectorAndRearmsOnStart() = scenario {
        api.boxes = listOf(box("a", refresh = 0))
        api.itemsResult = { ApiResult.Err(ApiFailure.Server(401, ErrorCode.UNAUTHORIZED, "no")) }
        val vm = started()
        var count = 0
        backgroundScope.launch(dispatcher) { vm.authLost.collect { count++ } }
        runCurrent()
        assertEquals(1, count)
        vm.start()
        runCurrent()
        assertEquals(2, count)
    }

    @Test fun repeatedDoneOnSameItemSendsOnce() = scenario {
        oneBox()
        val vm = started()
        vm.requestDone("a", "x")
        vm.requestDone("a", "x")
        runCurrent()
        assertTrue(api.actions.isEmpty())
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(1, api.actions.size)
    }

    @Test fun staleListResponseDoesNotResurrectDoneItem() = scenario {
        oneBox()
        val vm = started()
        val gate = CompletableDeferred<Unit>()
        api.gateNext = gate
        vm.refreshBox("a")
        runCurrent()
        vm.requestDone("a", "x")
        api.itemsByBox["a"] = listOf(item("y"))
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(listOf("y"), vm.visible("a"))
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf("y"), vm.state.value.boxes.getValue("a").items.map { it.id })
    }

    @Test fun profileChangeDropsRemovedBox() = scenario {
        api.boxes = listOf(box("a", refresh = 0), box("b", refresh = 0))
        val vm = started()
        api.boxes = listOf(box("a", refresh = 0))
        vm.refreshAll()
        runCurrent()
        assertFalse("b" in vm.state.value.boxes)
        api.itemCalls.clear()
        advanceTimeBy(10_000)
        runCurrent()
        assertFalse("b" in api.itemCalls)
    }

    @Test fun refreshAllListsEveryDescribedBoxWhenStopped() = scenario {
        api.boxes = listOf(box("a"), box("b"), box("c", describe = false))
        val vm = vm()
        vm.refreshAll()
        runCurrent()
        assertEquals(setOf("a", "b"), api.itemCalls.toSet())
        assertEquals(3, vm.state.value.boxes.size)
    }

    @Test fun failedProfileFetchKeepsPollingKnownBoxesAndRetries() = scenario {
        api.boxes = listOf(box("a", refresh = 5))
        val vm = started()
        vm.stop()
        val down = ApiFailure.Network(NetworkKind.CONNECT, "down")
        api.profileResult = { ApiResult.Err(down) }
        api.itemCalls.clear()
        vm.start()
        runCurrent()
        assertEquals(down, vm.state.value.unreachable)
        assertEquals(listOf("a"), api.itemCalls)
        api.profileResult = null
        advanceTimeBy(PROFILE_RETRY_MILLIS)
        runCurrent()
        assertNull(vm.state.value.unreachable)
        assertTrue(api.itemCalls.size > 1)
    }

    @Test fun firstProfileFetchRetriesUntilItLoads() = scenario {
        api.boxes = listOf(box("a"))
        api.profileResult = { ApiResult.Err(ApiFailure.Network(NetworkKind.CONNECT, "down")) }
        val vm = started()
        assertNull(vm.state.value.profile)
        advanceTimeBy(PROFILE_RETRY_MILLIS)
        runCurrent()
        assertEquals(2, api.profileCalls)
        api.profileResult = null
        advanceTimeBy(PROFILE_RETRY_MILLIS)
        runCurrent()
        assertNotNull(vm.state.value.profile)
        assertEquals(listOf("a"), api.itemCalls)
        advanceTimeBy(PROFILE_RETRY_MILLIS * 3)
        runCurrent()
        assertEquals(3, api.profileCalls)
    }

    @Test fun failedRefreshAllRetriesTheProfileWhilePolling() = scenario {
        oneBox()
        val vm = started()
        api.profileResult = { ApiResult.Err(ApiFailure.Network(NetworkKind.CONNECT, "down")) }
        vm.refreshAll()
        runCurrent()
        assertNotNull(vm.state.value.unreachable)
        api.profileResult = null
        advanceTimeBy(PROFILE_RETRY_MILLIS)
        runCurrent()
        assertNull(vm.state.value.unreachable)
    }

    @Test fun stoppedBoardDoesNotRetryTheProfile() = scenario {
        api.profileResult = { ApiResult.Err(ApiFailure.Network(NetworkKind.CONNECT, "down")) }
        val vm = started()
        vm.stop()
        advanceTimeBy(PROFILE_RETRY_MILLIS * 3)
        runCurrent()
        assertEquals(1, api.profileCalls)
    }

    @Test fun networkFailedDoneRestoresItem() = scenario {
        oneBox()
        api.actionResult = { ApiResult.Err(ApiFailure.Network(NetworkKind.CONNECT, "d")) }
        val vm = started()
        vm.requestDone("a", "x")
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(listOf("x", "y"), vm.visible("a"))
        assertEquals(BoardMessage.DoneFailed("Item x", ApiFailure.Network(NetworkKind.CONNECT, "d")), vm.state.value.message)
    }

    @Test fun undoAfterFlushHasNoEffect() = scenario {
        oneBox()
        val vm = started()
        vm.requestDone("a", "x")
        advanceTimeBy(5_000)
        runCurrent()
        val before = vm.state.value
        vm.undoDone()
        runCurrent()
        assertEquals(before, vm.state.value)
        assertEquals(1, api.actions.size)
    }

    @Test fun hiddenItemCannotBeDroppedOrReordered() = scenario {
        api.boxes = listOf(box("a"), box("b"))
        api.itemsByBox["a"] = listOf(item("x"))
        val vm = started()
        vm.requestDone("a", "x")
        vm.drop("a", "x", "b")
        vm.reorder("a", "x", 0)
        runCurrent()
        assertTrue(api.drops.isEmpty())
        assertTrue(api.actions.isEmpty())
    }

    @Test fun messageShownClearsOnlyCurrentMessage() = scenario {
        api.boxes = listOf(box("a"), box("b", accepts = false))
        api.itemsByBox["a"] = listOf(item("x"))
        val vm = started()
        vm.drop("a", "x", "b")
        val current = vm.state.value.message!!
        vm.messageShown(BoardMessage.DropRejected("other"))
        assertEquals(current, vm.state.value.message)
        vm.messageShown(current)
        assertNull(vm.state.value.message)
    }

    @Test fun rebindingUsesTheNewApiAndStopsPollingTheOld() = scenario {
        api.boxes = listOf(box("a", refresh = 5))
        api.itemsByBox["a"] = listOf(item("x"))
        val vm = started()
        val other = otherApi("a")
        vm.bind(other, "work")
        runCurrent()
        assertEquals(listOf("a-new"), vm.visible("a"))
        api.itemCalls.clear()
        advanceTimeBy(30_000)
        runCurrent()
        assertTrue(api.itemCalls.isEmpty())
        assertTrue(other.itemCalls.size > 1)
    }

    @Test fun rebindingSendsAPendingDoneThroughTheOldApi() = scenario {
        oneBox()
        val vm = started()
        vm.requestDone("a", "x")
        val other = otherApi("a")
        vm.bind(other, "work")
        runCurrent()
        assertEquals(listOf("a" to ActionRequest("x", "done")), api.actions)
        assertTrue(other.actions.isEmpty())
        assertNull(vm.state.value.pendingDone)
    }

    @Test fun lateUnauthorizedFromTheOldApiIsIgnoredAfterRebind() = scenario {
        oneBox()
        val vm = started()
        var lost = 0
        backgroundScope.launch(dispatcher) { vm.authLost.collect { lost++ } }
        api.itemsResult = { ApiResult.Err(ApiFailure.Server(401, ErrorCode.UNAUTHORIZED, "no")) }
        val gate = CompletableDeferred<Unit>()
        api.gateNext = gate
        vm.refreshBox("a")
        runCurrent()
        vm.bind(otherApi("a"), "work")
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        assertEquals(0, lost)
        assertEquals(listOf("a-new"), vm.visible("a"))
    }

    @Test fun bindingTheSameConnectionKeepsTheBoard() = scenario {
        oneBox()
        val vm = started()
        val before = vm.state.value
        api.itemCalls.clear()
        vm.bind(api, "work")
        runCurrent()
        assertEquals(before, vm.state.value)
        assertTrue(api.itemCalls.isEmpty())
    }

    @Test fun switchingProfileReloadsTheBoard() = scenario {
        oneBox()
        val vm = started()
        vm.bind(api, "home")
        runCurrent()
        assertEquals("home", vm.state.value.profile?.name)
    }
}
