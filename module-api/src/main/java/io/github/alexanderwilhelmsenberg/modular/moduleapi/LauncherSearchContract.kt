package io.github.alexanderwilhelmsenberg.modular.moduleapi

import org.json.JSONArray
import org.json.JSONObject

/** The v1 search capability carries local display metadata and opaque IDs. */
object LauncherSearchContract {
    const val MAX_RESULTS = 24
    const val MAX_QUERY_LENGTH = 160
    private const val MAX_WIRE_BYTES = 24_000
    private val idPattern = Regex("[A-Za-z0-9._-]{1,96}")

    data class Row(val id: String, val title: String, val keywords: String = "", val scope: Boolean = false)

    fun requireId(id: String) { require(idPattern.matches(id)) { "Invalid launcher search ID" } }

    fun requireQuery(query: String) {
        require(query.length in 1..MAX_QUERY_LENGTH && query.isNotBlank() && query.none(Char::isISOControl))
    }

    fun encode(rows: List<Row>, allowScopes: Boolean): String {
        validate(rows, allowScopes)
        return JSONArray().apply {
            rows.forEach { row ->
                put(JSONObject().put("id", row.id).put("title", row.title).put("keywords", row.keywords)
                    .put("scope", row.scope))
            }
        }.toString().also(::requireBounded)
    }

    fun decode(wire: String, allowScopes: Boolean): List<Row> {
        requireBounded(wire)
        val values = JSONArray(wire)
        require(values.length() <= MAX_RESULTS)
        return List(values.length()) { index ->
            val row = values.getJSONObject(index)
            Row(row.getString("id"), row.getString("title"), row.getString("keywords"), row.getBoolean("scope"))
        }.also { validate(it, allowScopes) }
    }

    private fun requireBounded(wire: String) { require(wire.toByteArray(Charsets.UTF_8).size <= MAX_WIRE_BYTES) }

    private fun validate(rows: List<Row>, allowScopes: Boolean) {
        require(rows.size <= MAX_RESULTS && rows.distinctBy { it.id }.size == rows.size)
        rows.forEach { row ->
            requireId(row.id)
            require(row.title.isNotBlank() && row.title.length <= 140 && row.title.none(Char::isISOControl))
            require(row.keywords.length <= 256 && row.keywords.none(Char::isISOControl))
            require(allowScopes || !row.scope)
        }
    }
}
