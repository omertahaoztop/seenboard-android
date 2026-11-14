package tr.omertahaoztop.focusdeck

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import tr.omertahaoztop.focusdeck.ui.FocusdeckTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tr.omertahaoztop.focusdeck.reminders.EXTRA_BOX
import tr.omertahaoztop.focusdeck.reminders.EXTRA_ITEM
import tr.omertahaoztop.focusdeck.ui.BoardHost
import tr.omertahaoztop.focusdeck.ui.Screen
import tr.omertahaoztop.focusdeck.ui.settings.SettingsScreen
import tr.omertahaoztop.focusdeck.ui.setup.ProfilePickScreen
import tr.omertahaoztop.focusdeck.ui.setup.SetupScreen
import tr.omertahaoztop.focusdeck.ui.setup.SetupViewModel
import okhttp3.HttpUrl
import tr.omertahaoztop.focusdeck.api.HttpFocusdeckApi

class MainActivity : ComponentActivity() {
    private var openItem by mutableStateOf<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openItem = reminderTarget(intent)
        val graph = (application as FocusdeckApp).graph
        setContent {
            FocusdeckTheme {
                FocusdeckRoot(graph, openItem) { openItem = null }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        kickSync(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        reminderTarget(intent)?.let { openItem = it }
    }

    private fun reminderTarget(intent: Intent): Pair<String, String>? {
        val box = intent.getStringExtra(EXTRA_BOX) ?: return null
        val item = intent.getStringExtra(EXTRA_ITEM) ?: return null
        return box to item
    }
}

private val ScreenSaver = Saver<Screen?, String>(
    save = {
        when (it) {
            Screen.Board -> "board"
            Screen.Settings -> "settings"
            Screen.Setup, is Screen.ProfilePick, null -> ""
        }
    },
    restore = {
        when (it) {
            "board" -> Screen.Board
            "settings" -> Screen.Settings
            else -> null
        }
    },
)

@Composable
private fun FocusdeckRoot(graph: AppGraph, openItem: Pair<String, String>?, onOpenItemHandled: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var screen by rememberSaveable(stateSaver = ScreenSaver) { mutableStateOf<Screen?>(null) }
    var askedThisRun by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(Unit) {
        if (screen == null) {
            screen = if (graph.settings.connection.first() == null) Screen.Setup else Screen.Board
        }
    }

    LaunchedEffect(screen) {
        if (screen != Screen.Board || askedThisRun) return@LaunchedEffect
        askedThisRun = true
        if (Build.VERSION.SDK_INT < 33) return@LaunchedEffect
        if (graph.settings.ui.first().notificationAsked) return@LaunchedEffect
        graph.settings.setNotificationAsked()
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val setupModel = remember {
        SetupViewModel(
            allowLocalHttp = BuildConfig.DEBUG,
            apiFor = { url: HttpUrl, token: String -> HttpFocusdeckApi(url, token) },
            save = { url, token, profile ->
                graph.settings.saveConnection(url, token, profile)
                kickSync(context)
            },
        )
    }

    val onAuthLost: () -> Unit = {
        scope.launch {
            graph.settings.clearToken()
            screen = Screen.Setup
        }
    }

    when (val s = screen) {
        null -> Unit
        Screen.Setup -> {
            val savedUrl by produceState<String?>(null) {
                value = graph.settings.savedUrl.first()?.toString().orEmpty()
            }
            if (savedUrl != null) {
                SetupScreen(savedUrl.orEmpty(), setupModel) { screen = it }
            }
        }
        is Screen.ProfilePick -> {
            val setupState by setupModel.state.collectAsState()
            ProfilePickScreen(s, setupState.error) { name ->
                scope.launch { setupModel.pick(name)?.let { screen = it } }
            }
        }
        Screen.Board -> BoardHost(
            graph = graph,
            openItem = openItem,
            onOpenItemHandled = onOpenItemHandled,
            onSettings = { screen = Screen.Settings },
            onAuthLost = onAuthLost,
        )
        Screen.Settings -> SettingsScreen(
            settings = graph.settings,
            api = graph::api,
            onBack = { screen = Screen.Board },
            onChangeConnection = { screen = Screen.Setup },
            onAuthLost = onAuthLost,
        )
    }
}
