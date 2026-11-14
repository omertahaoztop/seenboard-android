package tr.omertahaoztop.focusdeck.ui.actions

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import tr.omertahaoztop.focusdeck.api.Item

class DragStateTest {
    @Test fun cancelFromAnotherRowLeavesTheDragAlone() {
        val drag = DragState()
        drag.start("a", Item("x", "X"), Offset.Zero)
        drag.cancel("a", "y")
        drag.cancel("b", "x")
        assertNotNull(drag.active)
        drag.cancel("a", "x")
        assertNull(drag.active)
    }
}
