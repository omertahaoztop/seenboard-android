package tr.omertahaoztop.seenboard.ui.settings

import android.app.Application
import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tr.omertahaoztop.seenboard.api.ApiFailure
import tr.omertahaoztop.seenboard.api.ApiResult
import tr.omertahaoztop.seenboard.api.ErrorCode
import tr.omertahaoztop.seenboard.api.ProfilesResponse
import tr.omertahaoztop.seenboard.settings.SettingsStore
import tr.omertahaoztop.seenboard.settings.TokenCipher
import tr.omertahaoztop.seenboard.ui.actions.FakeApi
import tr.omertahaoztop.seenboard.ui.actions.waitForText
import java.io.File
import java.security.GeneralSecurityException

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "tr")
class SettingsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private class SwitchableCipher : TokenCipher {
        var broken = false
        override fun encrypt(plain: String): ByteArray {
            if (broken) throw GeneralSecurityException("key")
            return plain.toByteArray()
        }

        override fun decrypt(blob: ByteArray): String = String(blob)
    }

    private val cipher = SwitchableCipher()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val settings by lazy {
        SettingsStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }, cipher)
    }
    private val api = FakeApi(emptyList(), emptyMap())
    private var authLost = 0

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            ApplicationProvider.getApplicationContext<Context>(),
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun show(connected: Boolean = true) {
        if (connected) runBlocking { settings.saveConnection("https://deck.example/".toHttpUrl(), "tok", "main") }
        rule.setContent {
            MaterialTheme {
                SettingsScreen(
                    settings = settings,
                    api = { if (connected) api to "main" else null },
                    onBack = {},
                    onChangeConnection = {},
                    onAuthLost = { authLost++ },
                )
            }
        }
    }

    @Test
    fun pickingAProfileSavesIt() {
        api.profilesResult = ApiResult.Ok(ProfilesResponse(listOf("main", "home")))
        show()
        rule.onNodeWithText("Profili değiştir").performClick()
        rule.waitForText("home")
        rule.onNodeWithText("home").performClick()
        rule.waitUntil(5_000) { runBlocking { settings.connection.first()?.profile } == "home" }
    }

    @Test
    fun failedProfileSaveShowsAnError() {
        api.profilesResult = ApiResult.Ok(ProfilesResponse(listOf("main", "home")))
        show()
        rule.onNodeWithText("Profili değiştir").performClick()
        rule.waitForText("home")
        cipher.broken = true
        rule.onNodeWithText("home").performClick()
        rule.waitForText("Bağlantı bu cihaza kaydedilemedi.")
        assertEquals("main", runBlocking { settings.connection.first()?.profile })
    }

    @Test
    fun rejectedTokenOnProfileFetchSignsOut() {
        api.profilesResult = ApiResult.Err(ApiFailure.Server(401, ErrorCode.UNAUTHORIZED, "no"))
        show()
        rule.onNodeWithText("Profili değiştir").performClick()
        rule.waitUntil(5_000) { authLost == 1 }
    }

    @Test
    fun withoutAConnectionSettingsSaysSo() {
        show(connected = false)
        rule.waitForText("Bağlantı yok")
        rule.onNodeWithText("Bağlantı yok").assertIsDisplayed()
        rule.onNodeWithText("Profili değiştir").assertDoesNotExist()
    }
}
