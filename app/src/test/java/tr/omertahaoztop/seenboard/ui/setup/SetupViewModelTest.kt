package tr.omertahaoztop.seenboard.ui.setup

import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.omertahaoztop.seenboard.R
import tr.omertahaoztop.seenboard.api.ActionRequest
import tr.omertahaoztop.seenboard.api.ActionResponse
import tr.omertahaoztop.seenboard.api.ApiFailure
import tr.omertahaoztop.seenboard.api.ApiResult
import tr.omertahaoztop.seenboard.api.CaptureRequest
import tr.omertahaoztop.seenboard.api.CaptureResponse
import tr.omertahaoztop.seenboard.api.DropRequest
import tr.omertahaoztop.seenboard.api.DropResponse
import tr.omertahaoztop.seenboard.api.ErrorCode
import tr.omertahaoztop.seenboard.api.SeenboardApi
import tr.omertahaoztop.seenboard.api.ItemsResponse
import tr.omertahaoztop.seenboard.api.ProfileView
import tr.omertahaoztop.seenboard.api.ProfilesResponse
import tr.omertahaoztop.seenboard.api.RemindersResponse
import tr.omertahaoztop.seenboard.ui.Screen
import java.io.IOException
import java.security.GeneralSecurityException
import java.time.OffsetDateTime

private class FakeApi(private val result: ApiResult<ProfilesResponse>) : SeenboardApi {
    var calls = 0
    override suspend fun profiles(): ApiResult<ProfilesResponse> {
        calls++
        return result
    }
    override suspend fun profile(p: String): ApiResult<ProfileView> = error("unused")
    override suspend fun items(p: String, box: String): ApiResult<ItemsResponse> = error("unused")
    override suspend fun action(p: String, box: String, req: ActionRequest): ApiResult<ActionResponse> = error("unused")
    override suspend fun drop(p: String, box: String, req: DropRequest, key: String): ApiResult<DropResponse> = error("unused")
    override suspend fun capture(p: String, req: CaptureRequest, key: String): ApiResult<CaptureResponse> = error("unused")
    override suspend fun reminders(p: String, since: OffsetDateTime): ApiResult<RemindersResponse> = error("unused")
}

class SetupViewModelTest {
    private val saved = mutableListOf<Triple<String, String, String>>()
    private var api = FakeApi(ApiResult.Ok(ProfilesResponse(listOf("a"))))
    private var factoryCalls = 0

    private fun vm() = SetupViewModel(
        allowLocalHttp = false,
        apiFor = { _: HttpUrl, _: String -> factoryCalls++; api },
        save = { url, token, profile -> saved += Triple(url.toString(), token, profile) },
    )

    private fun profiles(vararg names: String, default: String? = null) {
        api = FakeApi(ApiResult.Ok(ProfilesResponse(names.toList(), default)))
    }

    @Test
    fun singleProfileGoesStraightToBoard() = runTest {
        profiles("work")
        assertEquals(Screen.Board, vm().connect("https://deck.example/", " tok "))
        assertEquals(listOf(Triple("https://deck.example/", "tok", "work")), saved)
    }

    @Test
    fun serverDefaultSkipsThePicker() = runTest {
        profiles("a", "b", default = "b")
        assertEquals(Screen.Board, vm().connect("https://deck.example/", "tok"))
        assertEquals("b", saved.single().third)
    }

    @Test
    fun twoProfilesWithoutDefaultAsksTheUser() = runTest {
        profiles("a", "b")
        val v = vm()
        assertEquals(Screen.ProfilePick(listOf("a", "b"), null), v.connect("https://deck.example/", "tok"))
        assertTrue(saved.isEmpty())
        assertEquals(Screen.Board, v.pick("b"))
        assertEquals(Triple("https://deck.example/", "tok", "b"), saved.single())
    }

    @Test
    fun unauthorizedShowsMappedError() = runTest {
        api = FakeApi(ApiResult.Err(ApiFailure.Server(401, ErrorCode.UNAUTHORIZED, "no")))
        val v = vm()
        assertNull(v.connect("https://deck.example/", "bad"))
        assertEquals(R.string.error_unauthorized, v.state.value.error)
        assertTrue(saved.isEmpty())
        assertEquals(false, v.state.value.busy)
    }

    @Test
    fun plainHttpIsRejectedWithoutARequest() = runTest {
        val v = vm()
        assertNull(v.connect("http://deck.example/", "tok"))
        assertEquals(R.string.setup_error_http, v.state.value.error)
        assertEquals(0, factoryCalls)
        assertEquals(0, api.calls)
    }

    @Test
    fun garbageUrlAndBlankTokenAreRejected() = runTest {
        val v = vm()
        assertNull(v.connect("not a url", "tok"))
        assertEquals(R.string.setup_error_url, v.state.value.error)
        assertNull(v.connect("https://deck.example/", "  "))
        assertEquals(R.string.setup_error_token, v.state.value.error)
        assertEquals(0, api.calls)
    }

    @Test
    fun emptyProfileListIsAnError() = runTest {
        profiles()
        val v = vm()
        assertNull(v.connect("https://deck.example/", "tok"))
        assertEquals(R.string.setup_error_no_profiles, v.state.value.error)
    }

    @Test
    fun unusableKeyShowsASaveErrorInsteadOfCrashing() = runTest {
        profiles("work")
        val v = SetupViewModel(false, { _: HttpUrl, _: String -> api }) { _, _, _ -> throw GeneralSecurityException("key") }
        assertNull(v.connect("https://deck.example/", "tok"))
        assertEquals(R.string.setup_error_save, v.state.value.error)
        assertEquals(false, v.state.value.busy)
    }

    @Test
    fun storageFailureAfterPickingShowsASaveError() = runTest {
        profiles("a", "b")
        val v = SetupViewModel(false, { _: HttpUrl, _: String -> api }) { _, _, _ -> throw IOException("disk") }
        v.connect("https://deck.example/", "tok")
        assertNull(v.pick("a"))
        assertEquals(R.string.setup_error_save, v.state.value.error)
        assertEquals(false, v.state.value.busy)
    }

    @Test
    fun profileListNeedsTheTokenFromThisSession() = runTest {
        profiles("a", "b")
        val v = vm()
        assertFalse(v.canPick)
        v.connect("https://deck.example/", "tok")
        assertTrue(v.canPick)
        v.pick("a")
        assertFalse(v.canPick)
    }
}
