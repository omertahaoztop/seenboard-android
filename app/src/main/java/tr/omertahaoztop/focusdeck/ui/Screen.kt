package tr.omertahaoztop.focusdeck.ui

sealed interface Screen {
    data object Setup : Screen
    data class ProfilePick(val profiles: List<String>, val default: String?) : Screen
    data object Board : Screen
    data object Settings : Screen
}
