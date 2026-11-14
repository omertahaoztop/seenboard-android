package tr.omertahaoztop.seenboard.ui

import androidx.compose.runtime.saveable.Saver

sealed interface Screen {
    data object Setup : Screen
    data class ProfilePick(val profiles: List<String>, val default: String?) : Screen
    data object Board : Screen
    data object Settings : Screen
}

internal val ScreenSaver = Saver<Screen?, ArrayList<String>>(
    save = {
        when (it) {
            Screen.Setup -> arrayListOf("setup")
            Screen.Board -> arrayListOf("board")
            Screen.Settings -> arrayListOf("settings")
            is Screen.ProfilePick -> arrayListOf("pick", it.default.orEmpty()).apply { addAll(it.profiles) }
            null -> arrayListOf()
        }
    },
    restore = {
        when (it.firstOrNull()) {
            "setup" -> Screen.Setup
            "board" -> Screen.Board
            "settings" -> Screen.Settings
            "pick" -> Screen.ProfilePick(it.drop(2), it[1].ifEmpty { null })
            else -> null
        }
    },
)
