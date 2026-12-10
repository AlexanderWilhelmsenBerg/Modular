package io.github.alexanderwilhelmsenberg.modular.addon.notifications

import android.content.Context
import java.time.LocalTime

internal data class DigestPreferences(
    val enabled: Boolean,
    val quietStartMinute: Int,
    val quietEndMinute: Int,
) {
    fun isQuiet(time: LocalTime): Boolean {
        val minute = time.hour * 60 + time.minute
        return when {
            quietStartMinute == quietEndMinute -> false
            quietStartMinute < quietEndMinute -> minute in quietStartMinute until quietEndMinute
            else -> minute >= quietStartMinute || minute < quietEndMinute
        }
    }
}

internal class NotificationPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("notification_choices", Context.MODE_PRIVATE)
    val allowed: Set<String> get() = prefs.getStringSet("allowed", emptySet()).orEmpty().toSet()
    val previews: Boolean get() = prefs.getBoolean("previews", false)
    val countsOnly: Boolean get() = prefs.getBoolean("counts_only", true)
    val media: Boolean get() = prefs.getBoolean("media", false)
    val digest: DigestPreferences get() = DigestPreferences(prefs.getBoolean("digest", false),
        prefs.getInt("quiet_start", 22 * 60), prefs.getInt("quiet_end", 7 * 60))
    var lastDigest: String?
        get() = prefs.getString("last_digest", null)
        set(value) { prefs.edit().putString("last_digest", value).apply() }

    fun setAllowed(packageName: String, allowed: Boolean) {
        val updated = if (allowed) this.allowed + packageName else this.allowed - packageName
        prefs.edit().putStringSet("allowed", updated).apply()
        NotificationAccess.allowedAppsChanged()
    }

    fun setPreviews(value: Boolean) = setFlag("previews", value)
    fun setCountsOnly(value: Boolean) = setFlag("counts_only", value)
    fun setMedia(value: Boolean) = setFlag("media", value)

    fun setDigest(value: DigestPreferences) {
        require(value.quietStartMinute in 0..1_439 && value.quietEndMinute in 0..1_439)
        prefs.edit().putBoolean("digest", value.enabled).putInt("quiet_start", value.quietStartMinute)
            .putInt("quiet_end", value.quietEndMinute).apply()
    }

    private fun setFlag(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
        NotificationAccess.invalidate()
    }
}
