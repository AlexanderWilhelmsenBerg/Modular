package io.github.alexanderwilhelmsenberg.modular.addon.notifications

import android.content.Context
import java.time.LocalTime

internal data class DigestPreferences(
    val enabled: Boolean,
    val startQuietHour: Int,
    val endQuietHour: Int,
) {
    fun isQuiet(time: LocalTime): Boolean = when {
        startQuietHour == endQuietHour -> false
        startQuietHour < endQuietHour -> time.hour in startQuietHour until endQuietHour
        else -> time.hour >= startQuietHour || time.hour < endQuietHour
    }
}

internal class NotificationPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("notification_choices", Context.MODE_PRIVATE)
    val allowed: Set<String> get() = prefs.getStringSet("allowed", emptySet()).orEmpty().toSet()
    val previews: Boolean get() = prefs.getBoolean("previews", false)
    val countsOnly: Boolean get() = prefs.getBoolean("counts_only", true)
    val media: Boolean get() = prefs.getBoolean("media", false)
    val digest: DigestPreferences get() = DigestPreferences(prefs.getBoolean("digest", false),
        prefs.getInt("quiet_start", 22), prefs.getInt("quiet_end", 7))
    var lastDigest: String?
        get() = prefs.getString("last_digest", null)
        set(value) { prefs.edit().putString("last_digest", value).apply() }

    fun setAllowed(packageName: String, allowed: Boolean) {
        val updated = if (allowed) this.allowed + packageName else this.allowed - packageName
        prefs.edit().putStringSet("allowed", updated).apply()
        NotificationAccess.invalidate()
    }

    fun setPreviews(value: Boolean) = setFlag("previews", value)
    fun setCountsOnly(value: Boolean) = setFlag("counts_only", value)
    fun setMedia(value: Boolean) = setFlag("media", value)

    fun setDigest(value: DigestPreferences) {
        require(value.startQuietHour in 0..23 && value.endQuietHour in 0..23)
        prefs.edit().putBoolean("digest", value.enabled).putInt("quiet_start", value.startQuietHour)
            .putInt("quiet_end", value.endQuietHour).apply()
    }

    private fun setFlag(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
        NotificationAccess.invalidate()
    }
}
