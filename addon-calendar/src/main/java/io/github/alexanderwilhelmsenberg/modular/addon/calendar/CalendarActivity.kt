package io.github.alexanderwilhelmsenberg.modular.addon.calendar

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.os.Bundle
import android.provider.CalendarContract
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.concurrent.Executors

class CalendarActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var repository: AgendaRepository
    private var revision = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = AgendaRepository(this)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grants: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grants)
        if (requestCode == CALENDAR_PERMISSION) refresh()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun refresh() {
        val request = ++revision
        val settings = repository.settings()
        val canRead = repository.canRead()
        display(settings, canRead, emptyList(), null)
        if (!canRead) return
        worker.execute {
            val calendars = repository.calendars().orEmpty()
            val events = repository.events(settings)
            runOnUiThread {
                if (!isDestroyed && request == revision) display(settings, repository.canRead(), calendars, events)
            }
        }
    }

    private fun display(settings: AgendaSettings, canRead: Boolean, calendars: List<AgendaCalendar>, events: List<AgendaEvent>?) {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
        }
        setContentView(ScrollView(this).apply { addView(content) })
        content.line("Agenda", 26f)
        if (!canRead) {
            content.line("Allow calendar access to show the calendars you select.", 16f)
            content.addView(Button(this).apply {
                text = "Allow calendar access"
                setOnClickListener { requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), CALENDAR_PERMISSION) }
            })
            return
        }
        content.addView(Button(this).apply { text = "Open calendar"; setOnClickListener { openCalendar() } })
        if (settings.calendars.isEmpty()) content.line("Select calendars to show your next events.", 16f)
        else if (events?.isEmpty() == true) content.line("No upcoming events", 16f)
        val zone = ZoneId.systemDefault()
        events.orEmpty().groupBy { it.date(zone) }.toSortedMap().forEach { (day, dayEvents) ->
            content.line(day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)), 18f)
            dayEvents.forEach { event ->
                content.line("${event.title} · ${event.timeLabel(LocalDate.now(zone), zone)}", 16f)
            }
        }
        content.line("Calendar selection", 20f)
        val selected = settings.calendars.toMutableSet()
        content.addView(CheckBox(this).apply {
            text = "Hide event titles"
            isChecked = settings.hideTitles
            setOnCheckedChangeListener { _, value ->
                repository.save(repository.settings().copy(hideTitles = value))
                refresh()
            }
        })
        calendars.forEach { calendar ->
            content.addView(CheckBox(this).apply {
                text = calendar.title
                isChecked = calendar.id in selected
                isEnabled = isChecked || selected.size < 32
                setOnCheckedChangeListener { _, value ->
                    if (value) selected.add(calendar.id) else selected.remove(calendar.id)
                    repository.save(repository.settings().copy(calendars = selected.toSet()))
                    refresh()
                }
            })
        }
    }

    private fun openCalendar() {
        val time = CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
        ContentUris.appendId(time, System.currentTimeMillis())
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, time.build())) }.onFailure {
            Toast.makeText(this, "No calendar app is available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun LinearLayout.line(label: String, size: Float) {
        addView(TextView(this@CalendarActivity).apply {
            text = label
            textSize = size
            setPadding(0, dp(6), 0, dp(8))
        })
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object { const val CALENDAR_PERMISSION = 42 }
}
