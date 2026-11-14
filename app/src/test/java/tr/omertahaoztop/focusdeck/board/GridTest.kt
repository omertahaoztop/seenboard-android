package tr.omertahaoztop.focusdeck.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.omertahaoztop.focusdeck.api.BoxView

class GridTest {
    private fun box(id: String, row: Int, col: Int, w: Int, h: Int) =
        BoxView(id = id, title = id, plugin = "p", row = row, col = col, width = w, height = h, refresh = 0)

    @Test
    fun gridSpecFindsEmptyColumns() {
        val spec = gridSpec(listOf(box("A", 0, 0, 1, 2), box("B", 0, 2, 1, 1), box("C", 1, 2, 2, 1)))
        assertEquals(GridSpec(columns = 4, rows = 2, emptyColumns = setOf(1)), spec)
    }

    @Test
    fun gridSpecOfNoBoxes() {
        assertEquals(GridSpec(0, 0, emptySet()), gridSpec(emptyList()))
    }

    @Test
    fun useGridThresholds() {
        assertTrue(useGrid(600f, 480f))
        assertFalse(useGrid(599f, 900f))
        assertFalse(useGrid(900f, 479f))
    }

    @Test
    fun rowHeightHasFloor() {
        assertEquals(112f, rowHeightDp(300f, 4), 0f)
        assertEquals(225f, rowHeightDp(900f, 4), 0f)
    }
}
