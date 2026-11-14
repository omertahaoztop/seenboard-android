package tr.omertahaoztop.focusdeck.board

import org.junit.Assert.assertEquals
import org.junit.Test
import tr.omertahaoztop.focusdeck.api.BoxView

class GroupingTest {
    private fun box(id: String, title: String = id) =
        BoxView(id = id, title = title, plugin = "p", row = 0, col = 0, width = 1, height = 1, refresh = 0)

    private fun sec(id: String) = Section(box(id), id)

    @Test
    fun splitTitleUsesFirstSeparator() {
        assertEquals("Mono" to "Redmine \u00B7 A\u00E7\u0131k", splitTitle("Mono \u00B7 Redmine \u00B7 A\u00E7\u0131k"))
        assertEquals(null to "Gmail", splitTitle("Gmail"))
        assertEquals(null to " \u00B7 Gmail", splitTitle(" \u00B7 Gmail"))
        assertEquals(null to "Mono\u00B7Gmail", splitTitle("Mono\u00B7Gmail"))
    }

    @Test
    fun groupTabsKeepsProfileOrder() {
        val tabs = groupTabs(
            listOf(
                box("1", "Mono \u00B7 A"),
                box("2", "Ki\u015fisel \u00B7 B"),
                box("3", "Mono \u00B7 C"),
                box("4", "D"),
            ),
        )
        assertEquals(listOf("Mono", "Ki\u015fisel", null), tabs.map { it.group })
        assertEquals(listOf(listOf("A", "C"), listOf("B"), listOf("D")), tabs.map { t -> t.sections.map { it.name } })
        assertEquals(listOf("1", "3"), tabs[0].sections.map { it.box.id })
    }

    @Test
    fun emptyBoxesMergeWhenCollapsed() {
        val s = listOf(sec("A"), sec("B"), sec("C"), sec("D"))
        val counts = mapOf("A" to 0, "B" to 0, "C" to 3, "D" to 0)

        assertEquals(
            listOf(
                ListRow.EmptyRun(listOf(s[0], s[1])),
                ListRow.Box(s[2], false),
                ListRow.EmptyRun(listOf(s[3])),
            ),
            listRows(s, counts, emptyMap()),
        )
        assertEquals(
            listOf(
                ListRow.Box(s[0], false),
                ListRow.EmptyRun(listOf(s[1])),
                ListRow.Box(s[2], false),
                ListRow.EmptyRun(listOf(s[3])),
            ),
            listRows(s, counts, mapOf("A" to false)),
        )
        assertEquals(
            listOf(
                ListRow.EmptyRun(listOf(s[0], s[1])),
                ListRow.Box(s[2], true),
                ListRow.EmptyRun(listOf(s[3])),
            ),
            listRows(s, counts, mapOf("C" to true)),
        )
    }

    @Test
    fun splittingEmptyRunsGivesEachBoxItsOwnCollapsedHeader() {
        val s = listOf(sec("A"), sec("B"), sec("C"))
        val rows = listOf(ListRow.EmptyRun(listOf(s[0], s[1])), ListRow.Box(s[2], false))
        assertEquals(
            listOf(ListRow.Box(s[0], true), ListRow.Box(s[1], true), ListRow.Box(s[2], false)),
            rows.splitEmptyRuns(),
        )
    }
}
