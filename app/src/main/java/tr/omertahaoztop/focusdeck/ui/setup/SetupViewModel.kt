package tr.omertahaoztop.focusdeck.ui.setup

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl
import tr.omertahaoztop.focusdeck.R
import tr.omertahaoztop.focusdeck.api.ApiResult
import tr.omertahaoztop.focusdeck.api.FocusdeckApi
import tr.omertahaoztop.focusdeck.api.UrlProblem
import tr.omertahaoztop.focusdeck.api.UrlProblemException
import tr.omertahaoztop.focusdeck.api.parseServerUrl
import tr.omertahaoztop.focusdeck.ui.Screen
import tr.omertahaoztop.focusdeck.ui.errorText
import java.io.IOException
import java.security.GeneralSecurityException

data class SetupState(val busy: Boolean = false, @StringRes val error: Int? = null)

class SetupViewModel(
    private val allowLocalHttp: Boolean,
    private val apiFor: (HttpUrl, String) -> FocusdeckApi,
    private val save: suspend (HttpUrl, String, String) -> Unit,
) : ViewModel() {
    private val _state = MutableStateFlow(SetupState())
    val state: StateFlow<SetupState> = _state.asStateFlow()

    private var pending: Pair<HttpUrl, String>? = null

    /** False after process death: the token behind a restored profile list is gone. */
    val canPick: Boolean get() = pending != null

    suspend fun connect(rawUrl: String, rawToken: String): Screen? {
        if (_state.value.busy) return null
        val url = parseServerUrl(rawUrl, allowLocalHttp).getOrElse {
            return fail(
                if ((it as? UrlProblemException)?.problem == UrlProblem.HTTP_NOT_ALLOWED) {
                    R.string.setup_error_http
                } else {
                    R.string.setup_error_url
                },
            )
        }
        val token = rawToken.trim()
        if (token.isEmpty()) return fail(R.string.setup_error_token)
        val api = try {
            apiFor(url, token)
        } catch (_: IllegalArgumentException) {
            return fail(R.string.setup_error_token)
        }
        _state.value = SetupState(busy = true)
        val result = try {
            api.profiles()
        } catch (e: Throwable) {
            _state.value = SetupState()
            throw e
        }
        val response = when (result) {
            is ApiResult.Ok -> result.value
            is ApiResult.Err -> return fail(errorText(result.failure))
        }
        val profiles = response.profiles
        val chosen = when {
            profiles.isEmpty() -> return fail(R.string.setup_error_no_profiles)
            profiles.size == 1 -> profiles.single()
            response.default != null && response.default in profiles -> response.default
            else -> {
                pending = url to token
                _state.value = SetupState()
                return Screen.ProfilePick(profiles, response.default)
            }
        }
        return finish(url, token, chosen)
    }

    suspend fun pick(profile: String): Screen? {
        val (url, token) = pending ?: return null
        return finish(url, token, profile)
    }

    private suspend fun finish(url: HttpUrl, token: String, profile: String): Screen? {
        val error = try {
            save(url, token, profile)
            null
        } catch (_: GeneralSecurityException) {
            R.string.setup_error_save
        } catch (_: IOException) {
            R.string.setup_error_save
        } finally {
            _state.value = SetupState()
        }
        if (error != null) return fail(error)
        pending = null
        return Screen.Board
    }

    private fun fail(@StringRes error: Int): Screen? {
        _state.value = SetupState(error = error)
        return null
    }
}
