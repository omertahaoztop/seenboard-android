package tr.omertahaoztop.seenboard.ui.actions

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tr.omertahaoztop.seenboard.api.BoxView
import tr.omertahaoztop.seenboard.api.SeenboardApi
import tr.omertahaoztop.seenboard.board.BoardViewModel
import tr.omertahaoztop.seenboard.settings.UiPrefs
import tr.omertahaoztop.seenboard.ui.board.BoardActions
import tr.omertahaoztop.seenboard.ui.board.BoardScreen
import tr.omertahaoztop.seenboard.ui.board.item

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr-w411dp-h891dp")
class DragDropTest {
    @get:Rule
    val rule = createComposeRule()

    private val collapsedCalls = mutableListOf<Pair<String, Boolean>>()

    private fun api() = FakeApi(
        listOf(
            testBox("a", "Mono · Alfa", DONE_REORDER, row = 0),
            testBox("b", "Mono · Bravo", DONE_ONLY, row = 1),
            testBox("c", "Mono · Charlie", NO_DROP, row = 2),
            testBox("d", "Mono · Delta", DONE_ONLY, row = 3),
        ),
        mapOf(
            "a" to listOf(item("a1", "A one"), item("a2", "A two"), item("a3", "A three")),
            "b" to listOf(item("b1", "B one"), item("b2", "B two"), item("b3", "B three")),
            "c" to listOf(item("c1", "C one")),
            "d" to listOf(item("d1", "D one")),
        ),
    )

    private fun show(api: SeenboardApi, ui: UiPrefs = UiPrefs(null, emptyMap(), false)) = rule.setContent { Board(api, ui) }

    @Composable
    private fun Board(api: SeenboardApi, ui: UiPrefs = UiPrefs(null, emptyMap(), false)) {
        MaterialTheme {
            BoardScreen(
                vm = viewModel<BoardViewModel> { BoardViewModel(api, "main") },
                ui = ui,
                actions = BoardActions({}, {}, { id, c -> collapsedCalls += id to c }, {}),
                openItem = null,
            )
        }
    }

    private fun centerOf(text: String): Offset {
        return rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.center
    }

    private fun pickUp(from: String) {
        rule.onNodeWithText(from).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun moveOver(from: String, delta: Offset) {
        rule.onNodeWithText(from).performTouchInput { moveBy(delta) }
    }

    private fun release(from: String) {
        rule.onNodeWithText(from).performTouchInput { up() }
        rule.waitForIdle()
    }

    private fun dragTo(from: String, to: String) {
        val delta = centerOf(to) - centerOf(from)
        pickUp(from)
        moveOver(from, delta)
        release(from)
    }

    @Test
    fun dropOnAnotherBoxSendsDrop() {
        val api = api()
        show(api)
        rule.waitForText("A one")
        dragTo("A one", "B two")
        rule.waitUntil(5_000) { api.drops.isNotEmpty() }
        assertEquals("b", api.drops.single().first)
        assertEquals("a1", api.drops.single().second.item.id)
    }

    @Test
    fun boxesThatRefuseDropsAreDimmedWhileDragging() {
        val api = api()
        show(api)
        rule.waitForText("A one")
        pickUp("A one")
        rule.waitForIdle()
        rule.onNodeWithTag("drop-dim", useUnmergedTree = true).assertExists()
        release("A one")
    }

    @Test
    fun droppingOnRefusingBoxSaysSoAndSendsNothing() {
        val api = api()
        show(api)
        rule.waitForText("A one")
        dragTo("A one", "C one")
        rule.waitForText("Mono · Charlie bırakma kabul etmiyor")
        assertTrue(api.drops.isEmpty())
    }

    @Test
    fun undoBarShowsWhileAnotherMessageIsUp() {
        val api = api()
        show(api)
        rule.waitForText("A one")
        dragTo("A one", "C one")
        rule.waitForText("Mono · Charlie bırakma kabul etmiyor")
        rule.onNodeWithText("B one").performTouchInput { swipeLeft() }
        rule.waitForText("Bitti: B one")
        rule.onNodeWithText("Mono · Charlie bırakma kabul etmiyor").assertIsDisplayed()
    }

    @Test
    fun droppingTwoRowsDownReordersWhenSupported() {
        val api = api()
        show(api)
        rule.waitForText("A one")
        dragTo("A one", "A three")
        rule.waitUntil(5_000) { api.actions.isNotEmpty() }
        val (box, req) = api.actions.single()
        assertEquals("a", box)
        assertEquals("reorder", req.action)
        assertEquals(2, req.args["position"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun droppingInsideBoxWithoutReorderDoesNothing() {
        val api = api()
        show(api)
        rule.waitForText("B one")
        dragTo("B one", "B three")
        rule.waitForIdle()
        idleMain(1)
        rule.waitForIdle()
        assertTrue(api.actions.isEmpty())
        assertTrue(api.drops.isEmpty())
    }

    @Test
    fun hoveringACollapsedSectionOpensItAndTakesTheDrop() {
        val api = api()
        show(api, UiPrefs(null, mapOf("d" to true), false))
        rule.waitForText("A one")
        val target = rule.onNodeWithTag("section-d").fetchSemanticsNode().boundsInRoot.center
        pickUp("A one")
        moveOver("A one", target - centerOf("A one"))
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        assertTrue(collapsedCalls.contains("d" to false))
        release("A one")
        rule.waitUntil(5_000) { api.drops.isNotEmpty() }
        assertEquals("d", api.drops.single().first)
    }

    @Test
    fun longPressWithoutMovingOpensMenuWithDoneAndMove() {
        val api = api()
        show(api)
        rule.waitForText("A one")
        pickUp("A one")
        release("A one")
        rule.onNodeWithText("Bitti").assertIsDisplayed()
        rule.onNodeWithText("Taşı…").assertIsDisplayed()
        rule.onNodeWithText("Taşı…").performClick()
        rule.onNode(hasText("Bravo") and hasAnyAncestor(isDialog())).performClick()
        rule.waitUntil(5_000) { api.drops.isNotEmpty() }
        assertEquals("b", api.drops.single().first)
    }

    @Test
    fun moveDialogSurvivesRecreation() {
        val api = api()
        val tester = StateRestorationTester(rule)
        tester.setContent { Board(api) }
        rule.waitForText("A one")
        pickUp("A one")
        release("A one")
        rule.onNodeWithText("Taşı…").performClick()
        tester.emulateSavedInstanceStateRestore()
        rule.onNode(hasText("Bravo") and hasAnyAncestor(isDialog())).performClick()
        rule.waitUntil(5_000) { api.drops.isNotEmpty() }
        assertEquals("b" to "a1", api.drops.single().let { it.first to it.second.item.id })
    }

    @Test
    @Config(qualifiers = "tr-w841dp-h701dp")
    fun sidewaysDragAfterLongPressDropsInsteadOfSwiping() {
        val api = FakeApi(
            listOf(
                BoxView("b", "Mono · Bravo", "p-b", 0, 0, 1, 1, 3600, DONE_ONLY),
                BoxView("a", "Mono · Alfa", "p-a", 0, 1, 1, 1, 3600, DONE_ONLY),
            ),
            mapOf("a" to listOf(item("a1", "A one")), "b" to listOf(item("b1", "B one"))),
        )
        show(api)
        rule.waitForText("A one")
        dragTo("A one", "B one")
        rule.waitUntil(5_000) { api.drops.isNotEmpty() }
        assertEquals("b", api.drops.single().first)
        assertTrue(rule.onAllNodes(hasText("Bitti: A one")).fetchSemanticsNodes().isEmpty())
        idleMain(6)
        rule.waitForIdle()
        assertTrue(api.actions.isEmpty())
    }

    @Test
    fun longPressOnRowWithoutActionsOpensNoMenu() {
        val api = FakeApi(listOf(testBox("a", "Mono · Alfa", NO_DONE)), mapOf("a" to listOf(item("a1", "A one"))))
        show(api)
        rule.waitForText("A one")
        pickUp("A one")
        release("A one")
        assertTrue(rule.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun emptyBoxTakesADropWhileDragging() {
        val api = FakeApi(
            listOf(testBox("a", "Mono · Alfa", DONE_ONLY, row = 0), testBox("e", "Mono · Echo", DONE_ONLY, row = 1)),
            mapOf("a" to listOf(item("a1", "A one"))),
        )
        show(api)
        rule.waitForText("A one")
        pickUp("A one")
        val target = rule.onNodeWithTag("section-e").fetchSemanticsNode().boundsInRoot.center
        moveOver("A one", target - centerOf("A one"))
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        assertTrue(collapsedCalls.contains("e" to false))
        release("A one")
        rule.waitUntil(5_000) { api.drops.isNotEmpty() }
        assertEquals("e", api.drops.single().first)
    }
}
