package tr.omertahaoztop.focusdeck.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private class ReversingCipher : TokenCipher {
        var failDecrypt = false
        override fun encrypt(plain: String): ByteArray = plain.reversed().toByteArray()
        override fun decrypt(blob: ByteArray): String? =
            if (failDecrypt) null else String(blob).reversed()
    }

    private val url = "https://focus.example/".toHttpUrl()

    private fun file() = File(tmp.root, "settings.preferences_pb")

    private val scopes = mutableListOf<CoroutineScope>()

    private fun dataStore(): DataStore<Preferences> {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        scopes += scope
        return PreferenceDataStoreFactory.create(scope = scope, produceFile = { file() })
    }

    private fun store(cipher: TokenCipher = ReversingCipher()) = SettingsStore(dataStore(), cipher)

    @After
    fun closeScopes() {
        scopes.forEach { it.cancel() }
    }

    @Test
    fun saveConnectionTrimsToken() = runTest {
        val s = store()
        s.saveConnection(url, "  t0k\n", "work")
        val c = s.connection.first()
        assertNotNull(c)
        assertEquals("t0k", c!!.token)
        assertEquals(url, c.url)
        assertEquals("work", c.profile)
    }

    @Test
    fun blankTokenIsRejected() = runTest {
        val s = store()
        try {
            s.saveConnection(url, "  ", "work")
            throw AssertionError("expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
        assertNull(s.connection.first())
    }

    @Test
    fun tokenIsNotStoredInPlainText() = runTest {
        val s = store()
        s.saveConnection(url, "t0k", "work")
        s.setSelectedTab("today")
        s.setCollapsed("b1", true)
        s.setNotificationAsked()
        val bytes = String(file().readBytes(), Charsets.ISO_8859_1)
        assertFalse(bytes.contains("t0k"))
        for (key in listOf("url", "token_enc", "profile", "tab", "collapsed_b1", "notification_asked")) {
            assertTrue("missing key $key", bytes.contains(key))
        }
    }

    @Test
    fun undecryptableTokenGivesNoConnection() = runTest {
        val cipher = ReversingCipher()
        val s = store(cipher)
        s.saveConnection(url, "t0k", "work")
        cipher.failDecrypt = true
        assertNull(s.connection.first())
        assertEquals(url, s.savedUrl.first())
    }

    @Test
    fun corruptBase64GivesNoConnection() = runTest {
        val ds = dataStore()
        val s = SettingsStore(ds, ReversingCipher())
        s.saveConnection(url, "t0k", "work")
        ds.edit { it[stringPreferencesKey("token_enc")] = "%%%" }
        assertNull(s.connection.first())
        assertEquals(url, s.savedUrl.first())
    }

    @Test
    fun clearTokenKeepsUrl() = runTest {
        val s = store()
        s.saveConnection(url, "t0k", "work")
        s.clearToken()
        assertNull(s.connection.first())
        assertEquals(url, s.savedUrl.first())
    }

    @Test
    fun collapsedOverridesPersist() = runTest {
        var s = store()
        assertEquals(UiPrefs(null, emptyMap(), false), s.ui.first())
        s.setCollapsed("b1", true)
        s.setCollapsed("b2", false)
        s.setCollapsed("b1", false)
        s.setCollapsed("b3", true)
        s.setSelectedTab("today")
        s.setNotificationAsked()
        scopes.forEach { it.cancel() }
        s = store()
        val ui = s.ui.first()
        assertEquals("today", ui.selectedTab)
        assertEquals(mapOf("b1" to false, "b2" to false, "b3" to true), ui.collapsed)
        assertTrue(ui.notificationAsked)
    }
}
