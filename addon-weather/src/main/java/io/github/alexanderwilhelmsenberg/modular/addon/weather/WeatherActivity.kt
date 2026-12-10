package io.github.alexanderwilhelmsenberg.modular.addon.weather

import android.app.Activity
import android.content.Intent
import android.location.Geocoder
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.concurrent.Executors

class WeatherActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var repository: WeatherRepository
    private lateinit var location: TextView
    private lateinit var details: TextView
    private lateinit var searchResults: LinearLayout
    private lateinit var query: EditText
    private var searchGeneration = 0
    private val update = object : Runnable {
        override fun run() {
            showForecast()
            if (repository.running()) handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = WeatherRepository(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (20 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
        }
        setContentView(ScrollView(this).apply { addView(layout) })
        layout.addView(TextView(this).apply { text = "Weather"; textSize = 26f })
        location = TextView(this).apply { textSize = 18f }
        layout.addView(location)
        query = EditText(this).apply {
            hint = "Search for a place or enter latitude, longitude"
            isSingleLine = true
            filters = arrayOf(InputFilter.LengthFilter(120))
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_SEARCH) false else { search(); true }
            }
        }
        layout.addView(query)
        layout.addView(Button(this).apply { text = "Search places"; setOnClickListener { search() } })
        searchResults = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        layout.addView(searchResults)
        layout.addView(CheckBox(this).apply {
            text = "Use Fahrenheit"
            isChecked = repository.fahrenheit()
            setOnCheckedChangeListener { _, checked -> repository.setFahrenheit(checked); showForecast() }
        })
        layout.addView(Button(this).apply { text = "Refresh forecast"; setOnClickListener { refresh() } })
        layout.addView(Button(this).apply {
            text = "Remove saved place"
            setOnClickListener { repository.clear(); showForecast() }
        })
        details = TextView(this).apply { textSize = 16f; setLineSpacing(4f, 1.1f) }
        layout.addView(details)
        layout.addView(Button(this).apply {
            text = MetForecast.ATTRIBUTION
            setOnClickListener {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://api.met.no/weatherapi/locationforecast/2.0/documentation"))) }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onPause() {
        handler.removeCallbacks(update)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun refresh() {
        repository.place()?.let { repository.refreshIfDue(it) }
        handler.removeCallbacks(update)
        handler.post(update)
    }

    @Suppress("DEPRECATION")
    private fun search() {
        val value = query.text.toString().trim()
        if (value.isBlank()) return
        val generation = ++searchGeneration
        searchResults.removeAllViews()
        searchResults.addView(TextView(this).apply { text = "Searching…" })
        worker.execute {
            val coords = value.split(',').takeIf { it.size == 2 }?.map { it.trim().toDoubleOrNull() }
            val manual = if (coords != null && coords[0] != null && coords[1] != null) {
                runCatching { WeatherPlace(GlanceContract.compactText(value, 80), coords[0]!!, coords[1]!!) }.getOrNull()
            } else null
            val candidates = if (manual != null) listOf(manual) else if (!Geocoder.isPresent()) emptyList() else
                runCatching {
                    Geocoder(this).getFromLocationName(value, 6).orEmpty().mapNotNull { address ->
                        if (!address.hasLatitude() || !address.hasLongitude()) return@mapNotNull null
                        val name = listOfNotNull(address.locality ?: address.featureName, address.adminArea, address.countryName)
                            .distinct().joinToString(", ").ifBlank { value }
                        WeatherPlace(GlanceContract.compactText(name, 80), address.latitude, address.longitude)
                    }.distinctBy(WeatherPlace::key)
                }.getOrDefault(emptyList())
            runOnUiThread {
                if (!isDestroyed && generation == searchGeneration) showPlaces(candidates)
            }
        }
    }

    private fun showPlaces(candidates: List<WeatherPlace>) {
        searchResults.removeAllViews()
        if (candidates.isEmpty()) searchResults.addView(TextView(this).apply {
            text = "No places found. Try another name or enter latitude, longitude."
        })
        candidates.forEach { place ->
            searchResults.addView(Button(this).apply {
                text = place.label
                setOnClickListener {
                    repository.select(place)
                    searchResults.removeAllViews()
                    refresh()
                }
            })
        }
    }

    private fun showForecast() {
        val place = repository.place()
        location.text = place?.label ?: "No place selected"
        val forecast = place?.let(repository::cached)
        if (forecast == null) {
            details.text = when {
                place == null -> "Choose a place to see a forecast."
                repository.running() -> "Refreshing forecast…"
                else -> "Forecast unavailable. Try again later."
            }
            return
        }
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(zone)
        val dayFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        val fahrenheit = repository.fahrenheit()
        val remaining = forecast.points.filter { it.time >= now }
        details.text = buildString {
            if (forecast.stale(now.toEpochMilli())) {
                appendLine("Offline or stale · Updated ${ageLabel(forecast.fetchedAtMillis, now.toEpochMilli())} ago")
                appendLine()
            }
            forecast.current(now)?.let { appendLine("${it.condition} · ${it.temperature(fahrenheit)}") }
            if (remaining.isNotEmpty()) {
                appendLine()
                appendLine("Hourly · Device time")
                remaining.take(12).forEach { point ->
                    appendLine("${timeFormat.format(point.time)} · ${point.temperature(fahrenheit)} · ${point.condition}")
                }
                appendLine()
                appendLine("Daily · Device time")
                remaining.groupBy { it.time.atZone(zone).toLocalDate() }.entries.take(7).forEach { (day, points) ->
                    val minimum = points.minBy(ForecastPoint::celsius).temperature(fahrenheit)
                    val maximum = points.maxBy(ForecastPoint::celsius).temperature(fahrenheit)
                    appendLine("${day.format(dayFormat)} · $minimum / $maximum")
                }
            }
        }
    }
}
