package tr.omertahaoztop.focusdeck.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import tr.omertahaoztop.focusdeck.AppGraph
import tr.omertahaoztop.focusdeck.R

@Composable
fun BoardHost(
    graph: AppGraph,
    openItem: Pair<String, String>?,
    onSettings: () -> Unit,
    onAuthLost: () -> Unit,
) {
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column {
            Text(stringResource(R.string.board_placeholder))
            TextButton(onClick = onSettings) { Text(stringResource(R.string.open_settings)) }
        }
    }
}
