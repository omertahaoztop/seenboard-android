package tr.omertahaoztop.focusdeck.ui.board

import tr.omertahaoztop.focusdeck.api.BoxView
import tr.omertahaoztop.focusdeck.api.Describe
import tr.omertahaoztop.focusdeck.api.Item
import tr.omertahaoztop.focusdeck.api.ProfileView
import tr.omertahaoztop.focusdeck.board.BoardState
import tr.omertahaoztop.focusdeck.board.BoxState
import tr.omertahaoztop.focusdeck.settings.UiPrefs

val NO_PREFS = UiPrefs(null, emptyMap(), false)

fun box(
    id: String,
    title: String,
    row: Int = 0,
    col: Int = 0,
    width: Int = 1,
    height: Int = 1,
    describe: Describe? = Describe(listOf("done"), true, false),
) = BoxView(id, title, "p", row, col, width, height, 60, describe)

fun item(id: String, title: String = "Item $id", overdue: Boolean = false) = Item(id, title, overdue = overdue)

fun boardState(
    vararg boxes: Pair<BoxView, List<Item>>,
    configure: (BoxView, BoxState) -> BoxState = { _, s -> s },
    unreachable: tr.omertahaoztop.focusdeck.api.ApiFailure? = null,
): BoardState = BoardState(
    profile = ProfileView("main", null, boxes.map { it.first }),
    boxes = boxes.associate { (b, items) -> b.id to configure(b, BoxState(b, items)) },
    unreachable = unreachable,
)

fun monoPersonalState() = boardState(
    box("r", "Mono · Redmine") to listOf(item("r1", "Red one", overdue = true), item("r2"), item("r3")),
    box("mi", "Mono · Inbox") to emptyList(),
    box("g", "Kişisel · Gmail") to listOf(item("g1", "Mail one"), item("g2")),
    box("pi", "Kişisel · Inbox") to emptyList(),
    box("pe", "Kişisel · Bu akşam") to emptyList(),
    box("pf", "Kişisel · Fikirler") to emptyList(),
    box("n", "Notlar") to listOf(item("n1", "Note one")),
)
