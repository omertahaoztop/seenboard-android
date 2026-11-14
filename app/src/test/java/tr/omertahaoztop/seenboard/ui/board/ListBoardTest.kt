package tr.omertahaoztop.seenboard.ui.board

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import tr.omertahaoztop.seenboard.api.Item
import tr.omertahaoztop.seenboard.api.ApiFailure
import tr.omertahaoztop.seenboard.api.ErrorCode
import tr.omertahaoztop.seenboard.api.NetworkKind
import tr.omertahaoztop.seenboard.api.ProfileView
import tr.omertahaoztop.seenboard.board.BoardState

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr-w411dp-h891dp")
class ListBoardTest {
    @get:Rule
    val rule = createComposeRule()

    private val collapsed = mutableListOf<Pair<String, Boolean>>()
    private val tabs = mutableListOf<String>()
    private var refreshes = 0
    private val dones = mutableListOf<Pair<String, String>>()

    private fun show(
        state: BoardState = monoPersonalState(),
        openItem: Pair<String, String>? = null,
    ) = rule.setContent {
        MaterialTheme {
            BoardContent(
                state = state,
                ui = NO_PREFS,
                actions = BoardActions({}, { tabs += it }, { id, c -> collapsed += id to c }, {}),
                openItem = openItem,
                onRefresh = { refreshes++ },
                onDone = { b, i -> dones += b to i },
            )
        }
    }

    @Test
    fun tabsShowGroupAndCount() {
        show()
        rule.onNodeWithText("Mono 3").assertIsDisplayed()
        rule.onNodeWithText("Kişisel 2").assertIsDisplayed()
        rule.onNodeWithText("Diğer 1").assertIsDisplayed()
    }

    @Test
    fun singleGroupHasNoTabBar() {
        show(boardState(box("a", "Mono · A") to listOf(item("a1")), box("b", "Mono · B") to emptyList()))
        rule.onAllNodesWithText("Mono 1").assertCountEquals(0)
        rule.onNodeWithText("Item a1").assertIsDisplayed()
    }

    @Test
    fun overdueDotMarksOnlyMonoTab() {
        show()
        rule.onAllNodesWithTag("overdue-dot", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun emptyBoxesMergeIntoOneRow() {
        show()
        rule.onNodeWithText("Kişisel 2").performClick()
        rule.onNodeWithText("Inbox · Bu akşam · Fikirler 0").assertIsDisplayed()
    }

    @Test
    fun headerTapCollapses() {
        show()
        rule.onNodeWithTag("section-r").performClick()
        assertEquals(listOf("r" to true), collapsed)
    }

    @Test
    fun swipeMovesToNextTab() {
        show()
        rule.onRoot().performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.onNodeWithText("Kişisel 2").assertIsSelected()
        assertEquals(listOf("Kişisel"), tabs)
        assertEquals(emptyList<Pair<String, String>>(), dones)
    }

    @Test
    fun swipeOnADoneRowMarksItDoneAndKeepsTheTab() {
        show()
        rule.onNodeWithText("Item r2").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        // SwipeToDismissBox asks confirmValueChange on every move past the threshold; the view model ignores repeats.
        assertEquals(listOf("r" to "r2"), dones.distinct())
        rule.onNodeWithText("Mono 3").assertIsSelected()
        assertEquals(emptyList<String>(), tabs)
    }

    @Test
    fun itemTapOpensFullPageDetail() {
        show()
        rule.onNodeWithText("Item r2").performClick()
        rule.onNodeWithText("Bitti").assertIsDisplayed()
        rule.onNodeWithText("Mono · Redmine").assertIsDisplayed()
    }

    @Test
    fun boxWithoutDescribeShowsError() {
        show(
            boardState(
                box("a", "Mono · A", describe = null) to emptyList(),
                configure = { _, s -> s.copy(error = "plugin exploded") },
            ),
        )
        rule.onNodeWithText("plugin exploded").assertIsDisplayed()
    }

    @Test
    fun unreachableBanner() {
        show(monoPersonalState().copy(unreachable = ApiFailure.Network(NetworkKind.CONNECT, "x")))
        rule.onNodeWithText("Sunucuya ulaşılamıyor · Sunucuya bağlanılamadı.").assertIsDisplayed()
    }

    @Test
    fun unreachableBannerOffersRetryBeforeAnyProfileLoaded() {
        show(BoardState(unreachable = ApiFailure.Network(NetworkKind.CONNECT, "x")))
        rule.onNodeWithText("Yeniden dene").performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun profileWithoutBoxesShowsEmptyStateWithRefresh() {
        show(BoardState(profile = ProfileView("main", null, emptyList())))
        rule.onNodeWithText("Bu profilde kutu yok").assertIsDisplayed()
        rule.onNodeWithText("Yenile").performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun staleBoxKeepsItemsAndShowsALocalizedFailure() {
        show(
            boardState(
                box("a", "Mono · A") to listOf(item("a1")),
                configure = { _, s -> s.copy(stale = true, failure = ApiFailure.Uncertain("SocketTimeoutException")) },
            ),
        )
        rule.onNodeWithText("Item a1").assertIsDisplayed()
        rule.onNodeWithText("Sunucu zamanında yanıt vermedi. İstek uygulanmış olabilir.").assertIsDisplayed()
        rule.onNodeWithText("SocketTimeoutException", substring = true).assertDoesNotExist()
    }

    @Test
    fun serverMessageShowsOnlyWhenTheFailureHasAnErrorBody() {
        show(
            boardState(
                box("a", "Mono · A") to listOf(item("a1")),
                box("b", "Mono · B", row = 1) to listOf(item("b1")),
                configure = { b, s ->
                    val failure = if (b.id == "a") ApiFailure.Server(502, ErrorCode.PLUGIN, "plugin down") else ApiFailure.Server(500, null, "HTTP 500")
                    s.copy(stale = true, failure = failure)
                },
            ),
        )
        rule.onNodeWithText("plugin down").assertIsDisplayed()
        rule.onNodeWithText("Sunucu bir hata döndürdü.").assertIsDisplayed()
        rule.onNodeWithText("HTTP 500").assertDoesNotExist()
    }

    private var open by mutableStateOf<Pair<String, String>?>(null)
    private var onBoard by mutableStateOf(true)
    private var handled = 0

    private fun showWithOpenItem(target: Pair<String, String>) {
        open = target
        rule.setContent {
            MaterialTheme {
                if (onBoard) {
                    BoardContent(
                        state = monoPersonalState(),
                        ui = NO_PREFS,
                        actions = BoardActions({}, {}, { _, _ -> }, {}),
                        openItem = open,
                        onOpenItemHandled = {
                            handled++
                            open = null
                        },
                        onRefresh = {},
                        onDone = { _, _ -> },
                    )
                }
            }
        }
    }

    @Test
    fun openItemIsHandledOnceAndTheSameItemCanOpenAgain() {
        showWithOpenItem("r" to "r2")
        rule.onNodeWithText("Bitti").assertIsDisplayed()
        assertEquals(1, handled)
        rule.onNodeWithText("Geri").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("Bitti").assertCountEquals(0)
        open = "r" to "r2"
        rule.waitForIdle()
        rule.onNodeWithText("Bitti").assertIsDisplayed()
        assertEquals(2, handled)
    }

    @Test
    fun returningToTheBoardDoesNotReopenAHandledItem() {
        showWithOpenItem("r" to "r2")
        rule.onNodeWithText("Bitti").assertIsDisplayed()
        rule.onNodeWithText("Geri").performClick()
        onBoard = false
        rule.waitForIdle()
        onBoard = true
        rule.waitForIdle()
        rule.onAllNodesWithText("Bitti").assertCountEquals(0)
    }

    @Test
    fun skeletonsWhileProfileLoads() {
        show(BoardState(loadingProfile = true))
        rule.onAllNodesWithTag("skeleton").assertCountEquals(3)
    }

    @Test
    fun dueTextCatchesUpWithTheClockOnResume() {
        var clock = ZonedDateTime.of(2026, 11, 14, 23, 50, 0, 0, ZoneId.of("Europe/Istanbul"))
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
            override val lifecycle: Lifecycle get() = registry
        }
        val state = boardState(box("a", "Mono · A") to listOf(Item("a1", "Kira", due = "2026-11-15")))
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                MaterialTheme {
                    BoardContent(
                        state = state,
                        ui = NO_PREFS,
                        actions = BoardActions({}, {}, { _, _ -> }, {}),
                        openItem = null,
                        onRefresh = {},
                        onDone = { _, _ -> },
                        clock = { clock },
                    )
                }
            }
        }
        rule.onNodeWithText("yarın").assertIsDisplayed()
        clock = clock.plusMinutes(20)
        rule.runOnIdle {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        rule.onNodeWithText("bugün").assertIsDisplayed()
    }
}
