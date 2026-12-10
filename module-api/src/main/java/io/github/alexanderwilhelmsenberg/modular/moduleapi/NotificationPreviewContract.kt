package io.github.alexanderwilhelmsenberg.modular.moduleapi

import org.json.JSONArray
import org.json.JSONObject

/** The current personal profile's explicitly permitted app summaries. No raw notification keys. */
object NotificationPreviewContract {
    const val MAX_PACKAGES = 64
    const val MAX_TEXT = 120
    private const val MAX_BYTES = 48_000
    private val androidPackage = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)*")
    private val opaqueId = Regex("[a-f0-9-]{36}")

    data class Summary(val packageName: String, val count: Int, val text: String?, val itemId: String)

    fun requirePackages(packages: Collection<String>) {
        require(packages.size in 1..MAX_PACKAGES && packages.distinct().size == packages.size)
        require(packages.all { it.length <= 255 && androidPackage.matches(it) })
    }

    fun requireItemId(itemId: String) { require(opaqueId.matches(itemId)) }

    fun encode(rows: List<Summary>, packages: Collection<String>): String {
        validate(rows, packages)
        return JSONArray().apply {
            rows.forEach { row ->
                put(JSONObject().put("packageName", row.packageName).put("count", row.count)
                    .put("text", row.text ?: JSONObject.NULL).put("itemId", row.itemId))
            }
        }.toString().also(::requireBounded)
    }

    fun decode(wire: String, packages: Collection<String>): List<Summary> {
        requireBounded(wire)
        val data = JSONArray(wire)
        require(data.length() <= MAX_PACKAGES)
        return List(data.length()) { index ->
            val row = data.getJSONObject(index)
            Summary(row.getString("packageName"), row.getInt("count"),
                if (row.isNull("text")) null else row.getString("text"), row.getString("itemId"))
        }.also { validate(it, packages) }
    }

    private fun requireBounded(wire: String) { require(wire.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) }

    private fun validate(rows: List<Summary>, packages: Collection<String>) {
        requirePackages(packages)
        require(rows.size <= packages.size && rows.distinctBy(Summary::packageName).size == rows.size)
        rows.forEach {
            require(it.packageName in packages && it.count in 1..999)
            require(it.text == null || (it.text.isNotBlank() && it.text.length <= MAX_TEXT && it.text.none(Char::isISOControl)))
            requireItemId(it.itemId)
        }
    }
}
