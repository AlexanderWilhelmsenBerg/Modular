package io.github.alexanderwilhelmsenberg.modular.addon.weather

import io.github.alexanderwilhelmsenberg.modular.homefeatures.R
import android.app.PendingIntent
import android.content.Intent
import android.os.IBinder
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Action
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Icon
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Kind
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Snapshot
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.State
import io.github.alexanderwilhelmsenberg.modular.moduleapi.StandardCapabilities
import io.github.alexanderwilhelmsenberg.modular.modulesdk.BaseModuleService
import io.github.alexanderwilhelmsenberg.modular.modulesdk.GlanceEndpoint
import io.github.alexanderwilhelmsenberg.modular.modulesdk.ModuleInstanceContext
import io.github.alexanderwilhelmsenberg.modular.modulesdk.glanceActivityIntent
import java.time.Instant

class WeatherService : BaseModuleService() {
    override val descriptorJson: String by lazy {
        resources.openRawResource(R.raw.weather_module_descriptor).bufferedReader().use { it.readText() }
    }

    override fun createCapability(context: ModuleInstanceContext, capabilityId: String): IBinder? {
        if (capabilityId != StandardCapabilities.WorkspaceGlance.wireValue) return null
        val weather = WeatherRepository(this)
        return object : GlanceEndpoint(context) {
            override fun snapshot(): Snapshot {
                val place = weather.place() ?: return Snapshot(Kind.WEATHER, State.SETUP_REQUIRED,
                    "Weather", "Choose a place", Icon.CLOUD, listOf(Action("setup", "Set up", Icon.OPEN)))
                val forecast = weather.cached(place)
                weather.refreshIfDue(place, forecast)
                val now = Instant.now()
                val point = forecast?.current(now) ?: forecast?.points?.lastOrNull()
                val open = listOf(Action("open", "Forecast", Icon.OPEN))
                if (point == null || forecast == null) return Snapshot(Kind.WEATHER, State.UNAVAILABLE,
                    "Weather", if (weather.running()) "Refreshing forecast" else "Forecast unavailable",
                    Icon.CLOUD, open, refreshAfterMillis = 5_000L)
                val stale = forecast.stale(now.toEpochMilli())
                val label = GlanceContract.compactText(place.label, 58).ifBlank { "Weather" }
                val age = if (stale) " · Updated ${ageLabel(forecast.fetchedAtMillis, now.toEpochMilli())} ago" else ""
                return Snapshot(Kind.WEATHER, if (stale) State.STALE else State.READY,
                    "${point.condition} · ${point.temperature(weather.fahrenheit())}",
                    "$label$age", point.icon, open, refreshAfterMillis = 30_000L)
            }

            override fun perform(actionId: String): PendingIntent? {
                if (actionId != "setup" && actionId != "open") return null
                return glanceActivityIntent(this@WeatherService, 0,
                    Intent(this@WeatherService, WeatherActivity::class.java))
            }
        }
    }
}

internal fun ageLabel(fetchedAt: Long, now: Long): String {
    val minutes = ((now - fetchedAt) / 60_000).coerceAtLeast(0)
    return if (minutes < 60) "${minutes}m" else "${minutes / 60}h"
}
