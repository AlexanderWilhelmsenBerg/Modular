package io.github.alexanderwilhelmsenberg.modular.addon.calendar

import android.Manifest
import android.app.KeyguardManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Instances
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal data class AgendaCalendar(val id: Long, val title: String)
internal data class AgendaSettings(val calendars: Set<Long>, val hideTitles: Boolean = false)

internal data class AgendaEvent(val begin: Long, val end: Long, val allDay: Boolean, val title: String) {
    fun date(zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(begin).atZone(if (allDay) ZoneOffset.UTC else zone).toLocalDate()

    fun effectiveEnd(zone: ZoneId): Long = if (allDay) {
        Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
    } else end

    fun timeLabel(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String {
        val time = if (allDay) "All day" else Instant.ofEpochMilli(begin).atZone(zone)
            .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        val date = date(zone)
        return if (date == today || date.isBefore(today)) time else
            "${date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))} · $time"
    }
}

internal class AgendaRepository(private val context: Context) {
    private val preferences = context.getSharedPreferences("agenda", Context.MODE_PRIVATE)

    fun canRead() = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
        context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked != true

    fun settings() = AgendaSettings(
        preferences.getStringSet("calendars", emptySet()).orEmpty().mapNotNull(String::toLongOrNull).take(32).toSet(),
        preferences.getBoolean("hide_titles", false),
    )

    fun save(settings: AgendaSettings) {
        require(settings.calendars.size <= 32)
        preferences.edit().putStringSet("calendars", settings.calendars.map(Long::toString).toSet())
            .putBoolean("hide_titles", settings.hideTitles).apply()
    }

    fun calendars(): List<AgendaCalendar>? {
        if (!canRead()) return null
        return runCatching {
            context.contentResolver.query(
                Calendars.CONTENT_URI, arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME),
                "${Calendars.CALENDAR_ACCESS_LEVEL} >= ?", arrayOf(Calendars.CAL_ACCESS_READ.toString()),
                Calendars.CALENDAR_DISPLAY_NAME,
            )?.use { cursor ->
                buildList {
                    while (size < 200 && cursor.moveToNext()) {
                        add(AgendaCalendar(cursor.getLong(0), cursor.getString(1).orEmpty().ifBlank { "Calendar" }))
                    }
                }
            }
        }.getOrNull()?.takeIf { canRead() }
    }

    fun events(
        settings: AgendaSettings,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<AgendaEvent>? {
        if (!canRead()) return null
        if (settings.calendars.isEmpty()) return emptyList()
        val begin = now.minus(Duration.ofDays(2)).toEpochMilli()
        val end = now.plus(Duration.ofDays(14)).toEpochMilli()
        val uri = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, begin)
            ContentUris.appendId(it, end)
        }.build()
        val projection = arrayOf(Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.TITLE)
        val ids = settings.calendars.take(32).map(Long::toString)
        return runCatching {
            context.contentResolver.query(uri, projection,
                "${Instances.CALENDAR_ID} IN (${ids.joinToString(",") { "?" }}) AND " +
                    "(${Instances.STATUS} IS NULL OR ${Instances.STATUS} != ?)",
                (ids + "2").toTypedArray(), "${Instances.BEGIN} ASC")?.use { cursor ->
                buildList {
                    while (size < 40 && cursor.moveToNext()) {
                        val title = if (settings.hideTitles) "Event" else cursor.getString(3).orEmpty().ifBlank { "Event" }
                        val event = AgendaEvent(cursor.getLong(0), cursor.getLong(1), cursor.getInt(2) != 0, title)
                        if (event.effectiveEnd(zone) > now.toEpochMilli()) add(event)
                    }
                }
            }
        }.getOrNull()?.takeIf { canRead() }
    }
}
