package tr.omertahaoztop.focusdeck.api

import java.time.OffsetDateTime

interface FocusdeckApi {
    suspend fun profiles(): ApiResult<ProfilesResponse>
    suspend fun profile(p: String): ApiResult<ProfileView>
    suspend fun items(p: String, box: String): ApiResult<ItemsResponse>
    suspend fun action(p: String, box: String, req: ActionRequest): ApiResult<ActionResponse>
    suspend fun drop(p: String, box: String, req: DropRequest, key: String): ApiResult<DropResponse>
    suspend fun capture(p: String, req: CaptureRequest, key: String): ApiResult<CaptureResponse>
    suspend fun reminders(p: String, since: OffsetDateTime): ApiResult<RemindersResponse>
}
