package tr.omertahaoztop.seenboard.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tr.omertahaoztop.seenboard.BuildConfig
import tr.omertahaoztop.seenboard.R
import tr.omertahaoztop.seenboard.api.ApiFailure
import tr.omertahaoztop.seenboard.api.ApiResult
import tr.omertahaoztop.seenboard.api.SeenboardApi
import tr.omertahaoztop.seenboard.kickSync
import tr.omertahaoztop.seenboard.settings.SettingsStore
import tr.omertahaoztop.seenboard.ui.errorText
import java.io.IOException
import java.security.GeneralSecurityException

@Composable
fun SettingsScreen(
    settings: SettingsStore,
    api: suspend () -> Pair<SeenboardApi, String>?,
    onBack: () -> Unit,
    onChangeConnection: () -> Unit,
    onAuthLost: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var connected by remember { mutableStateOf<Boolean?>(null) }
    var server by remember { mutableStateOf("") }
    var profile by remember { mutableStateOf("") }
    var profiles by remember { mutableStateOf<List<String>?>(null) }
    var loadingProfiles by remember { mutableStateOf(false) }
    var profileError by remember { mutableStateOf<Int?>(null) }
    var notificationsOn by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val conn = settings.connection.first()
        connected = conn != null
        if (conn != null) {
            server = conn.url.toString()
            profile = conn.profile
        }
    }
    LifecycleResumeEffect(Unit) {
        notificationsOn = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose { }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)

        Text(stringResource(R.string.settings_server), style = MaterialTheme.typography.titleSmall)
        Text(if (connected == false) stringResource(R.string.settings_no_connection) else server)
        OutlinedButton(onClick = onChangeConnection, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_change_connection))
        }
        HorizontalDivider()

        if (connected == true) {
            Text(stringResource(R.string.settings_profile), style = MaterialTheme.typography.titleSmall)
            Text(profile)
            val list = profiles
            if (list == null) {
                OutlinedButton(
                    enabled = !loadingProfiles,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        scope.launch {
                            loadingProfiles = true
                            profileError = null
                            val (client, _) = api() ?: run {
                                loadingProfiles = false
                                connected = false
                                return@launch
                            }
                            when (val res = client.profiles()) {
                                is ApiResult.Ok -> profiles = res.value.profiles
                                is ApiResult.Err ->
                                    if ((res.failure as? ApiFailure.Server)?.status == 401) {
                                        onAuthLost()
                                    } else {
                                        profileError = errorText(res.failure)
                                    }
                            }
                            loadingProfiles = false
                        }
                    },
                ) {
                    Text(stringResource(if (loadingProfiles) R.string.settings_profile_loading else R.string.settings_change_profile))
                }
            } else {
                list.forEach { name ->
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                val conn = settings.connection.first() ?: run {
                                    connected = false
                                    return@launch
                                }
                                profileError = null
                                try {
                                    settings.saveConnection(conn.url, conn.token, name)
                                } catch (_: GeneralSecurityException) {
                                    profileError = R.string.setup_error_save
                                    return@launch
                                } catch (_: IOException) {
                                    profileError = R.string.setup_error_save
                                    return@launch
                                }
                                profile = name
                                profiles = null
                                kickSync(context)
                            }
                        },
                    ) { Text(name) }
                }
            }
            profileError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            HorizontalDivider()
        }

        Text(stringResource(R.string.settings_notifications), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(if (notificationsOn) R.string.settings_notifications_on else R.string.settings_notifications_off))
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            },
        ) { Text(stringResource(R.string.settings_notifications_open)) }
        HorizontalDivider()

        Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME))
        TextButton(onClick = onBack) { Text(stringResource(R.string.settings_back)) }
    }
}
