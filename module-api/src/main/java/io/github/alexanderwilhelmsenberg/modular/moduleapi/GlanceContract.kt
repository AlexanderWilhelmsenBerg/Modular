package io.github.alexanderwilhelmsenberg.modular.moduleapi

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Bounds the compact data exchanged by Workspace Glance v1. Providers own detailed screens. */
object GlanceContract {
    const val MIN_REFRESH_MILLIS = 5_000L
    const val MAX_REFRESH_MILLIS = 60_000L
    private const val MAX_BYTES = 8_192
    private val actionId = Regex("[A-Za-z0-9_-]{1,80}")
    private val forbiddenBidi = setOf('\u202a', '\u202b', '\u202c', '\u202d', '\u202e', '\u2066', '\u2067', '\u2068', '\u2069')

    enum class Kind { CALENDAR, WEATHER, NOW_PLAYING }
    enum class State { READY, EMPTY, SETUP_REQUIRED, STALE, UNAVAILABLE }
    enum class Icon { CALENDAR, SUN, CLOUD, RAIN, SNOW, STORM, MUSIC, PLAY, PAUSE, NEXT, PREVIOUS, OPEN }

    data class Action(val id: String, val label: String, val icon: Icon)

    data class Snapshot(
        val kind: Kind,
        val state: State,
        val title: String,
        val subtitle: String? = null,
        val icon: Icon,
        val actions: List<Action> = emptyList(),
        val refreshAfterMillis: Long = 15_000L,
    )

    /** Produces one readable line from provider text such as an event title. */
    fun compactText(value: String, maxCodePoints: Int = 120): String {
        require(maxCodePoints in 1..160)
        val cleaned = buildString {
            for (char in value.take(1_024)) {
                when {
                    char in forbiddenBidi -> Unit
                    char.isWhitespace() || char.isISOControl() -> append(' ')
                    else -> append(char)
                }
            }
        }.trim().replace(Regex(" +"), " ")
        val end = cleaned.offsetByCodePoints(0, minOf(cleaned.codePointCount(0, cleaned.length), maxCodePoints))
        return cleaned.substring(0, end)
    }

    fun encode(snapshot: Snapshot): String {
        validate(snapshot)
        return JsonObject(buildMap {
            put("kind", JsonPrimitive(snapshot.kind.name))
            put("state", JsonPrimitive(snapshot.state.name))
            put("title", JsonPrimitive(snapshot.title))
            snapshot.subtitle?.let { put("subtitle", JsonPrimitive(it)) }
            put("icon", JsonPrimitive(snapshot.icon.name))
            put("refreshAfterMillis", JsonPrimitive(snapshot.refreshAfterMillis))
            put("actions", JsonArray(snapshot.actions.map {
                JsonObject(mapOf("id" to JsonPrimitive(it.id), "label" to JsonPrimitive(it.label),
                    "icon" to JsonPrimitive(it.icon.name)))
            }))
        }).toString().also(::validateSize)
    }

    fun decode(raw: String): Snapshot {
        validateSize(raw)
        val root = Json.parseToJsonElement(raw) as? JsonObject ?: throw IllegalArgumentException("Invalid glance snapshot")
        require(root.keys.all { it in setOf("kind", "state", "title", "subtitle", "icon", "actions", "refreshAfterMillis") }) {
            "Invalid glance fields"
        }
        val actions = root["actions"] as? JsonArray ?: throw IllegalArgumentException("Invalid glance actions")
        require(actions.size <= 4) { "Too many glance actions" }
        val refresh = (root["refreshAfterMillis"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
            ?: throw IllegalArgumentException("Invalid glance refresh")
        return Snapshot(
            Kind.valueOf(field(root, "kind")), State.valueOf(field(root, "state")), field(root, "title"),
            root["subtitle"]?.let { field(root, "subtitle") }, Icon.valueOf(field(root, "icon")),
            actions.map {
                val action = it as? JsonObject ?: throw IllegalArgumentException("Invalid glance action")
                require(action.keys == setOf("id", "label", "icon")) { "Invalid glance action fields" }
                Action(field(action, "id"), field(action, "label"), Icon.valueOf(field(action, "icon")))
            }, refresh,
        ).also(::validate)
    }

    fun requireActionId(id: String) = require(actionId.matches(id)) { "Invalid glance action ID" }

    private fun validateSize(raw: String) {
        require(raw.length <= MAX_BYTES && raw.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) {
            "Glance snapshot is too large"
        }
    }

    private fun field(root: JsonObject, key: String): String =
        (root[key] as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.contentOrNull
            ?: throw IllegalArgumentException("Invalid glance text")

    private fun validate(snapshot: Snapshot) {
        fun validText(value: String, max: Int) =
            value.isNotBlank() && value.length <= max && value.none {
                it.isISOControl() || it in forbiddenBidi || it == '\u2028' || it == '\u2029'
            }
        require(validText(snapshot.title, 160) && snapshot.subtitle?.let { validText(it, 160) } != false) {
            "Invalid glance title or subtitle"
        }
        require(snapshot.refreshAfterMillis in MIN_REFRESH_MILLIS..MAX_REFRESH_MILLIS) { "Invalid glance refresh" }
        require(snapshot.actions.size <= 4 && snapshot.actions.map(Action::id).distinct().size == snapshot.actions.size) {
            "Invalid glance actions"
        }
        snapshot.actions.forEach {
            requireActionId(it.id)
            require(validText(it.label, 48)) { "Invalid glance action label" }
        }
    }
}
