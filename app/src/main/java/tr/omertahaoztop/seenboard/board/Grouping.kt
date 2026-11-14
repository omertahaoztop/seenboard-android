package tr.omertahaoztop.seenboard.board

import tr.omertahaoztop.seenboard.api.BoxView

const val TITLE_SEPARATOR = " \u00B7 "

fun splitTitle(title: String): Pair<String?, String> {
    val i = title.indexOf(TITLE_SEPARATOR)
    if (i <= 0) return null to title
    return title.substring(0, i) to title.substring(i + TITLE_SEPARATOR.length)
}

data class Section(val box: BoxView, val name: String)

data class Tab(val group: String?, val sections: List<Section>)

fun groupTabs(boxes: List<BoxView>): List<Tab> {
    val groups = LinkedHashMap<String?, MutableList<Section>>()
    for (box in boxes) {
        val (group, name) = splitTitle(box.title)
        groups.getOrPut(group) { mutableListOf() }.add(Section(box, name))
    }
    return groups.map { (group, sections) -> Tab(group, sections) }
}

sealed interface ListRow {
    data class Box(val section: Section, val collapsed: Boolean) : ListRow
    data class EmptyRun(val sections: List<Section>) : ListRow
}

fun List<ListRow>.splitEmptyRuns(): List<ListRow> = flatMap { row ->
    if (row is ListRow.EmptyRun) row.sections.map { ListRow.Box(it, collapsed = true) } else listOf(row)
}

fun listRows(sections: List<Section>, counts: Map<String, Int>, overrides: Map<String, Boolean>): List<ListRow> {
    val rows = mutableListOf<ListRow>()
    val run = mutableListOf<Section>()
    fun flush() {
        if (run.isNotEmpty()) rows.add(ListRow.EmptyRun(run.toList()))
        run.clear()
    }
    for (section in sections) {
        val id = section.box.id
        val empty = (counts[id] ?: 0) == 0
        val collapsed = overrides[id] ?: empty
        if (empty && collapsed) {
            run.add(section)
        } else {
            flush()
            rows.add(ListRow.Box(section, collapsed))
        }
    }
    flush()
    return rows
}
