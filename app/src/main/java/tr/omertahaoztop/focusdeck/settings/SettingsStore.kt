package tr.omertahaoztop.focusdeck.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Base64

data class Connection(val url: HttpUrl, val token: String, val profile: String)

data class UiPrefs(
    val selectedTab: String?,
    val collapsed: Map<String, Boolean>,
    val notificationAsked: Boolean,
)

class SettingsStore(
    private val store: DataStore<Preferences>,
    private val cipher: TokenCipher,
) {
    val connection: Flow<Connection?> = store.data.map { p ->
        val url = p[URL]?.toHttpUrlOrNull()
        val enc = p[TOKEN_ENC]
        val profile = p[PROFILE]
        if (url == null || enc == null || profile == null) {
            null
        } else {
            val blob = try {
                Base64.getDecoder().decode(enc)
            } catch (_: IllegalArgumentException) {
                null
            }
            val token = blob?.let { cipher.decrypt(it) }
            token?.let { Connection(url, it, profile) }
        }
    }

    val savedUrl: Flow<HttpUrl?> = store.data.map { it[URL]?.toHttpUrlOrNull() }

    suspend fun saveConnection(url: HttpUrl, token: String, profile: String) {
        val trimmed = token.trim()
        require(trimmed.isNotEmpty()) { "token is blank" }
        val enc = Base64.getEncoder().encodeToString(cipher.encrypt(trimmed))
        store.edit {
            it[URL] = url.toString()
            it[TOKEN_ENC] = enc
            it[PROFILE] = profile
        }
    }

    suspend fun clearToken() {
        store.edit { it.remove(TOKEN_ENC) }
    }

    val ui: Flow<UiPrefs> = store.data.map { p ->
        val collapsed = buildMap {
            for ((key, value) in p.asMap()) {
                val name = key.name
                if (name.startsWith(COLLAPSED_PREFIX) && value is Boolean) {
                    put(name.removePrefix(COLLAPSED_PREFIX), value)
                }
            }
        }
        UiPrefs(p[TAB], collapsed, p[NOTIFICATION_ASKED] ?: false)
    }

    suspend fun setSelectedTab(group: String) {
        store.edit { it[TAB] = group }
    }

    suspend fun setCollapsed(boxId: String, collapsed: Boolean) {
        store.edit { it[booleanPreferencesKey(COLLAPSED_PREFIX + boxId)] = collapsed }
    }

    suspend fun setNotificationAsked() {
        store.edit { it[NOTIFICATION_ASKED] = true }
    }

    private companion object {
        const val COLLAPSED_PREFIX = "collapsed_"
        val URL = stringPreferencesKey("url")
        val TOKEN_ENC = stringPreferencesKey("token_enc")
        val PROFILE = stringPreferencesKey("profile")
        val TAB = stringPreferencesKey("tab")
        val NOTIFICATION_ASKED = booleanPreferencesKey("notification_asked")
    }
}
