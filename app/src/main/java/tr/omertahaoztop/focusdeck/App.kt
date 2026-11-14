package tr.omertahaoztop.focusdeck

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.ExistingWorkPolicy
import kotlinx.coroutines.flow.first
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import tr.omertahaoztop.focusdeck.api.FocusdeckApi
import tr.omertahaoztop.focusdeck.api.HttpFocusdeckApi
import tr.omertahaoztop.focusdeck.api.defaultClient
import tr.omertahaoztop.focusdeck.capture.CaptureHost
import tr.omertahaoztop.focusdeck.capture.CaptureQueue
import tr.omertahaoztop.focusdeck.capture.CaptureSender
import tr.omertahaoztop.focusdeck.capture.captureQueueStore
import tr.omertahaoztop.focusdeck.capture.enqueueCaptureDrain
import tr.omertahaoztop.focusdeck.reminders.AndroidAlarms
import tr.omertahaoztop.focusdeck.reminders.ReminderHost
import tr.omertahaoztop.focusdeck.reminders.ReminderStore
import tr.omertahaoztop.focusdeck.reminders.ReminderSync
import tr.omertahaoztop.focusdeck.reminders.enqueueReminderSync
import tr.omertahaoztop.focusdeck.reminders.reminderStateStore
import tr.omertahaoztop.focusdeck.settings.KeystoreTokenCipher
import tr.omertahaoztop.focusdeck.settings.SettingsStore
import java.time.Instant

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** The board rebinds on a new api instance, so an unchanged connection must keep its instance. */
internal class ApiCache(private val create: (HttpUrl, String) -> FocusdeckApi) {
    private var last: Triple<HttpUrl, String, FocusdeckApi>? = null

    @Synchronized
    fun get(url: HttpUrl, token: String): FocusdeckApi {
        last?.let { (u, t, api) -> if (u == url && t == token) return api }
        return create(url, token).also { last = Triple(url, token, it) }
    }
}

class AppGraph(context: Context) {
    private val appContext = context.applicationContext
    private val client: OkHttpClient = defaultClient()
    private val apis = ApiCache { url, token -> HttpFocusdeckApi(url, token, client) }

    val settings = SettingsStore(appContext.settingsDataStore, KeystoreTokenCipher())
    val captureQueue = CaptureQueue(captureQueueStore(appContext))
    val reminderStore = ReminderStore(reminderStateStore(appContext))

    /** Connection and profile, or null when not set up or the saved token is unusable. */
    suspend fun api(): Pair<FocusdeckApi, String>? {
        val conn = settings.connection.first() ?: return null
        val api = try {
            apis.get(conn.url, conn.token)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return api to conn.profile
    }

    /** Not cached: setup tries connections that may never be saved. */
    fun apiFor(url: HttpUrl, token: String): FocusdeckApi = HttpFocusdeckApi(url, token, client)

    val captureSender = CaptureSender(
        captureQueue,
        onSent = { enqueueReminderSync(appContext, periodic = false) },
        api = ::api,
    )

    private val alarms = AndroidAlarms(appContext)
    val reminderSync = ReminderSync(::api, reminderStore, alarms, alarms, Instant::now)
}

class FocusdeckApp : Application(), CaptureHost, ReminderHost {
    lateinit var graph: AppGraph
        private set

    override val captureSender: CaptureSender get() = graph.captureSender
    override val reminderSync: ReminderSync get() = graph.reminderSync
    override val reminderStore: ReminderStore get() = graph.reminderStore

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        enqueueCaptureDrain(this)
        enqueueReminderSync(this, periodic = true)
        enqueueReminderSync(this, periodic = false)
    }
}

/** Sends queued notes now instead of after a pending backoff, and syncs reminders. */
fun kickSync(context: Context) {
    enqueueCaptureDrain(context, ExistingWorkPolicy.REPLACE)
    enqueueReminderSync(context, periodic = false)
}
