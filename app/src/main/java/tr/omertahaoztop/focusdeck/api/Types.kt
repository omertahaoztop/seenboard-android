package tr.omertahaoztop.focusdeck.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

val ApiJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

@Serializable
data class ProfilesResponse(val profiles: List<String>, val default: String? = null)

@Serializable
data class ProfileView(
    val name: String,
    @SerialName("capture_into") val captureInto: String? = null,
    val boxes: List<BoxView>,
)

@Serializable
data class BoxView(
    val id: String,
    val title: String,
    val plugin: String,
    val row: Int,
    val col: Int,
    val width: Int,
    val height: Int,
    val refresh: Long,
    val describe: Describe? = null,
    val error: String? = null,
)

@Serializable
data class Describe(
    val actions: List<String>,
    @SerialName("accepts_drop") val acceptsDrop: Boolean,
    val reminders: Boolean,
)

@Serializable
data class Source(val plugin: String, val id: String)

@Serializable
data class Link(val label: String, val url: String)

@Serializable
data class Item(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val url: String? = null,
    val due: String? = null,
    val overdue: Boolean = false,
    val source: Source? = null,
    val description: String? = null,
    val labels: List<String> = emptyList(),
    val from: String? = null,
    val links: List<Link> = emptyList(),
)

@Serializable
data class ItemsResponse(val items: List<Item>, @SerialName("listed_at") val listedAt: String)

@Serializable
data class ActionRequest(
    val item: String,
    val action: String,
    val args: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class ActionResponse(val item: Item? = null)

@Serializable
data class DropRequest(val item: Item, val from: Source? = null)

@Serializable
data class DropResponse(val item: Item)

@Serializable
data class CaptureRequest(val text: String, val at: String, val lang: String)

@Serializable
data class CaptureResponse(@SerialName("box") val boxId: String, val item: Item)

@Serializable
data class BoxReminder(@SerialName("box") val boxId: String, val at: String, val item: Item)

@Serializable
data class RemindersResponse(val reminders: List<BoxReminder>)
