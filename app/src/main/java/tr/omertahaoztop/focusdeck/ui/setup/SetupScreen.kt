package tr.omertahaoztop.focusdeck.ui.setup

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tr.omertahaoztop.focusdeck.R
import tr.omertahaoztop.focusdeck.ui.Screen

const val URL_TAG = "setup-url"
const val TOKEN_TAG = "setup-token"

@Composable
fun SetupScreen(
    savedUrl: String,
    viewModel: SetupViewModel,
    onCancel: (() -> Unit)? = null,
    onResult: (Screen) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val scope = rememberCoroutineScope()
    SetupForm(
        initialUrl = savedUrl,
        busy = state.busy,
        error = state.error,
        onConnect = { url, token ->
            scope.launch { viewModel.connect(url, token)?.let(onResult) }
        },
        onCancel = onCancel,
    )
}

@Composable
fun SetupForm(
    initialUrl: String,
    busy: Boolean,
    @StringRes error: Int?,
    onConnect: (url: String, token: String) -> Unit,
    onCancel: (() -> Unit)? = null,
) {
    BackHandler(enabled = onCancel != null) { onCancel?.invoke() }
    var url by rememberSaveable { mutableStateOf(initialUrl) }
    var token by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text(stringResource(R.string.setup_url_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth().testTag(URL_TAG),
        )
        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text(stringResource(R.string.setup_token_label)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth().testTag(TOKEN_TAG),
        )
        if (error != null) {
            Text(stringResource(error), color = MaterialTheme.colorScheme.error)
        }
        Button(onClick = { onConnect(url, token) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (busy) R.string.setup_connecting else R.string.setup_connect))
        }
        if (onCancel != null) {
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}

@Composable
fun ProfilePickScreen(pick: Screen.ProfilePick, @StringRes error: Int?, onPick: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.profile_pick_title), style = MaterialTheme.typography.headlineMedium)
        if (error != null) {
            Text(stringResource(error), color = MaterialTheme.colorScheme.error)
        }
        pick.profiles.forEach { name ->
            TextButton(onClick = { onPick(name) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (name == pick.default) stringResource(R.string.profile_pick_default, name) else name)
            }
        }
    }
}
