package io.github.alexanderwilhelmsenberg.modular.addon.weather

import android.content.Context
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Icon
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URL
import java.time.Instant
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

internal data class WeatherPlace(val label: String, val latitude: Double, val longitude: Double) {
    val key = String.format(Locale.ROOT, "%.4f,%.4f", latitude, longitude)

    init {
        require(label.isNotBlank() && label.length <= 160 && latitude in -90.0..90.0 && longitude in -180.0..180.0)
    }
}

internal data class ForecastPoint(val time: Instant, val celsius: Double, val symbol: String) {
    private val name get() = symbol.substringBefore('_')

    fun temperature(fahrenheit: Boolean): String {
        val temperature = if (fahrenheit) celsius * 9 / 5 + 32 else celsius
        return "${temperature.roundToInt()}°${if (fahrenheit) "F" else "C"}"
    }

    val condition get() = when {
        "thunder" in name || "thunder" in symbol -> "Thunderstorms"
        "sleet" in name -> "Sleet"
        "snow" in name -> "Snow"
        "rain" in name -> "Rain"
        "fog" in name -> "Fog"
        name == "clearsky" -> "Clear"
        name == "fair" -> "Mostly clear"
        name == "partlycloudy" -> "Partly cloudy"
        name == "cloudy" -> "Cloudy"
        else -> "Forecast"
    }

    val icon get() = when {
        "thunder" in symbol -> Icon.STORM
        "snow" in name || "sleet" in name -> Icon.SNOW
        "rain" in name -> Icon.RAIN
        name == "clearsky" || name == "fair" -> Icon.SUN
        else -> Icon.CLOUD
    }
}

internal data class WeatherForecast(
    val placeKey: String,
    val fetchedAtMillis: Long,
    val freshUntilMillis: Long,
    val lastModified: String?,
    val points: List<ForecastPoint>,
) {
    fun stale(now: Long) = now >= freshUntilMillis
    fun current(now: Instant): ForecastPoint? = points.lastOrNull { it.time <= now }
        ?.takeIf { now.toEpochMilli() - it.time.toEpochMilli() <= 90 * 60_000 }
        ?: points.firstOrNull { it.time > now }
}

internal object MetForecast {
    const val ATTRIBUTION = "Forecast from MET Norway · CC BY 4.0"
    const val FORECAST_URL = "https://api.met.no/weatherapi/locationforecast/2.0/compact"

    fun parse(body: String): List<ForecastPoint> {
        val series = JSONObject(body).getJSONObject("properties").getJSONArray("timeseries")
        return (0 until minOf(series.length(), 240)).mapNotNull { index ->
            val entry = series.getJSONObject(index)
            val data = entry.getJSONObject("data")
            val value = data.getJSONObject("instant").getJSONObject("details").getDouble("air_temperature")
            if (!value.isFinite() || value !in -100.0..100.0) return@mapNotNull null
            val symbol = listOf("next_1_hours", "next_6_hours", "next_12_hours").firstNotNullOfOrNull { key ->
                data.optJSONObject(key)?.optJSONObject("summary")?.optString("symbol_code")?.takeIf { it.isNotBlank() }
            }.orEmpty()
            ForecastPoint(Instant.parse(entry.getString("time")), value, symbol)
        }.distinctBy(ForecastPoint::time).sortedBy(ForecastPoint::time)
    }
}

internal class WeatherRepository(context: Context) {
    private val preferences = context.getSharedPreferences("forecast", Context.MODE_PRIVATE)

    fun place(): WeatherPlace? = runCatching {
        val item = JSONObject(requireNotNull(preferences.getString("place", null)))
        WeatherPlace(item.getString("label"), item.getDouble("lat"), item.getDouble("lon"))
    }.getOrNull()

    fun select(place: WeatherPlace) {
        preferences.edit().putString("place", JSONObject().put("label", place.label)
            .put("lat", place.latitude).put("lon", place.longitude).toString()).apply()
    }

    fun clear() = preferences.edit().remove("place").remove("cached").remove("last_request").apply()

    fun fahrenheit() = preferences.getBoolean("fahrenheit", false)
    fun setFahrenheit(value: Boolean) = preferences.edit().putBoolean("fahrenheit", value).apply()

    fun cached(place: WeatherPlace): WeatherForecast? = runCatching {
        val cached = JSONObject(requireNotNull(preferences.getString("cached", null)))
        if (cached.getString("key") != place.key) return null
        val points = cached.getJSONArray("points")
        WeatherForecast(place.key, cached.getLong("fetchedAt"), cached.getLong("freshUntil"),
            cached.optString("lastModified").takeIf { it.isNotBlank() },
            List(minOf(points.length(), 240)) { index ->
                val row = points.getJSONArray(index)
                ForecastPoint(Instant.ofEpochMilli(row.getLong(0)), row.getDouble(1), row.getString(2))
            })
    }.getOrNull()

    fun running() = running.get()

    /** Refreshes only for a saved place while visible or when requested from the weather add-on. */
    fun refreshIfDue(selected: WeatherPlace, previous: WeatherForecast? = cached(selected)): Boolean {
        val now = System.currentTimeMillis()
        if (place()?.key != selected.key || previous?.stale(now) == false) return false
        if (now - preferences.getLong("last_request", 0) in 0 until MIN_REFRESH_MILLIS) return false
        if (!running.compareAndSet(false, true)) return false
        preferences.edit().putLong("last_request", now).apply()
        executor.execute {
            try {
                val updated = download(selected, previous, now)
                if (place()?.key == selected.key) save(updated)
            } catch (_: Exception) {
                // Keep the last forecast for the selected place while offline.
            } finally {
                running.set(false)
            }
        }
        return true
    }

    private fun download(place: WeatherPlace, previous: WeatherForecast?, now: Long): WeatherForecast {
        val (lat, lon) = place.key.split(',')
        val connection = URL("${MetForecast.FORECAST_URL}?lat=$lat&lon=$lon").openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "ModularWeather/0.1 (https://github.com/AlexanderWilhelmsenBerg/Modular)")
            previous?.lastModified?.takeIf { it.length < 80 && it.none(Char::isISOControl) }?.let {
                connection.setRequestProperty("If-Modified-Since", it)
            }
            val status = connection.responseCode
            val expiry = maxOf(connection.getHeaderFieldDate("Expires", now + 30 * 60_000), now + MIN_REFRESH_MILLIS)
            if (status == 304 && previous != null) return previous.copy(fetchedAtMillis = now, freshUntilMillis = expiry)
            check(status == 200) { "Forecast request failed" }
            val points = connection.inputStream.use { MetForecast.parse(it.readBounded()) }
            check(points.isNotEmpty()) { "No forecast data" }
            return WeatherForecast(place.key, now, expiry, connection.getHeaderField("Last-Modified"), points)
        } finally {
            connection.disconnect()
        }
    }

    private fun InputStream.readBounded(): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8_192)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(output.size() + count <= 1_048_576) { "Forecast exceeds size limit" }
            output.write(buffer, 0, count)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private fun save(value: WeatherForecast) {
        val points = JSONArray(value.points.map { JSONArray(listOf(it.time.toEpochMilli(), it.celsius, it.symbol)) })
        val data = JSONObject().put("key", value.placeKey).put("fetchedAt", value.fetchedAtMillis)
            .put("freshUntil", value.freshUntilMillis).put("lastModified", value.lastModified.orEmpty()).put("points", points)
        preferences.edit().putString("cached", data.toString()).apply()
    }

    private companion object {
        const val MIN_REFRESH_MILLIS = 15 * 60_000L
        val executor = Executors.newSingleThreadExecutor()
        val running = AtomicBoolean(false)
    }
}
