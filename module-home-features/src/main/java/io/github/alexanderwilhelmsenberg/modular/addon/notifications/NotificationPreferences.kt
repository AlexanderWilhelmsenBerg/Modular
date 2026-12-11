package io.github.alexanderwilhelmsenberg.modular.addon.notifications

import android.content.Context
import java.time.DayOfWeek
import java.time.LocalDateTime

data class QuietHours(
    val startMinute: Int,
    val endMinute: Int,
    val enabled: Boolean = true,
) {
    init {
        require(startMinute in 0..1439 && endMinute in 0..1439)
    }

    val spansMidnight: Boolean get() = enabled && startMinute > endMinute

    internal fun startsTodayAt(minute: Int): Boolean =
        enabled && minute >= startMinute && (spansMidnight || minute < endMinute)
}

data class DigestPreferences(
    val enabled: Boolean,
    val defaultQuietHours: QuietHours,
    val dayOverrides: Map<DayOfWeek, QuietHours> = emptyMap(),
) {
    fun quietHours(day: DayOfWeek): QuietHours = dayOverrides[day] ?: defaultQuietHours

    fun isQuiet(now: LocalDateTime): Boolean {
        val minute = now.hour * 60 + now.minute
        val today = quietHours(now.dayOfWeek)
        val yesterday = quietHours(now.dayOfWeek.minus(1))
        return today.startsTodayAt(minute) || (yesterday.spansMidnight && minute < yesterday.endMinute)
    }
}

class NotificationPreferences(context: Context) {
    private val context = context.applicationContext
    private val prefs = this.context.getSharedPreferences("notification_choices", Context.MODE_PRIVATE)
    val allowed: Set<String> get() = prefs.getStringSet("allowed", emptySet()).orEmpty().toSet()
    val previews: Boolean get() = prefs.getBoolean("previews", false)
    val countsOnly: Boolean get() = prefs.getBoolean("counts_only", true)
    val media: Boolean get() = prefs.getBoolean("media", false)
    val digest: DigestPreferences
        get() {
            // An unset day inherits the earlier daily schedule.
            val defaults = QuietHours(prefs.getInt("quiet_start", 22 * 60), prefs.getInt("quiet_end", 7 * 60))
            val overrides = DayOfWeek.entries.mapNotNull { day ->
                val key = "quiet_day_${day.value}"
                if (!prefs.contains("${key}_start")) return@mapNotNull null
                day to QuietHours(
                    prefs.getInt("${key}_start", defaults.startMinute),
                    prefs.getInt("${key}_end", defaults.endMinute),
                    prefs.getBoolean("${key}_enabled", true),
                )
            }.toMap()
            return DigestPreferences(prefs.getBoolean("digest", false), defaults, overrides)
        }

    fun hasNotificationAccess(): Boolean = NotificationAccess.notificationAccessGranted(context)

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

    fun setDigestEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("digest", enabled).apply()
        DigestJob.schedule(context)
    }

    fun setQuietHours(day: DayOfWeek, hours: QuietHours) {
        val key = "quiet_day_${day.value}"
        prefs.edit()
            .putInt("${key}_start", hours.startMinute)
            .putInt("${key}_end", hours.endMinute)
            .putBoolean("${key}_enabled", hours.enabled)
            .apply()
    }

    internal fun setDailyQuietHours(hours: QuietHours) {
        prefs.edit().putInt("quiet_start", hours.startMinute).putInt("quiet_end", hours.endMinute).apply()
    }

    private fun setFlag(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
        NotificationAccess.invalidate()
    }
}
