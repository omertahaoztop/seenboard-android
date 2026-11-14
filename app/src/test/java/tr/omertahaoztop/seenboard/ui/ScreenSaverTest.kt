package tr.omertahaoztop.seenboard.ui

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenSaverTest {
    private val scope = SaverScope { true }

    private fun roundTrip(screen: Screen?): Screen? =
        with(ScreenSaver) { scope.save(screen) }?.let { ScreenSaver.restore(it) }

    @Test
    fun everyScreenSurvivesRecreation() {
        listOf(
            Screen.Setup,
            Screen.Board,
            Screen.Settings,
            Screen.ProfilePick(listOf("work", "home"), "home"),
            Screen.ProfilePick(listOf("work", "home"), null),
        ).forEach { assertEquals(it, roundTrip(it)) }
    }

    @Test
    fun undecidedScreenStaysUndecided() {
        assertEquals(null, roundTrip(null))
    }
}
