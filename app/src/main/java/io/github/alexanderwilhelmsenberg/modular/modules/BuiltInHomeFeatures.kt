package io.github.alexanderwilhelmsenberg.modular.modules

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import io.github.alexanderwilhelmsenberg.modular.addon.calendar.CalendarActivity
import io.github.alexanderwilhelmsenberg.modular.addon.calendar.CalendarService
import io.github.alexanderwilhelmsenberg.modular.addon.notifications.NotificationsActivity
import io.github.alexanderwilhelmsenberg.modular.addon.notifications.NotificationsModuleService
import io.github.alexanderwilhelmsenberg.modular.addon.weather.WeatherActivity
import io.github.alexanderwilhelmsenberg.modular.addon.weather.WeatherService
import io.github.alexanderwilhelmsenberg.modular.security.ModuleIdentity

/** Built-ins use the same widget and workspace contracts as independent add-ons. */
internal enum class BuiltInHomeFeature(
    val title: String,
    val description: String,
    val widgetName: String,
    val widgetKeywords: String,
    val providerId: String,
    private val service: Class<*>,
    private val settings: Class<out Activity>,
    private val legacySuffix: String,
) {
    AGENDA("Agenda", "Choose calendars and event privacy", "Agenda", "Calendar",
        "io.github.alexanderwilhelmsenberg.modular.calendar", CalendarService::class.java,
        CalendarActivity::class.java, "calendar"),
    WEATHER("Weather", "Choose a location and temperature units", "Weather", "Forecast",
        "io.github.alexanderwilhelmsenberg.modular.weather", WeatherService::class.java,
        WeatherActivity::class.java, "weather"),
    NOTIFICATIONS("Notifications & Media", "Inbox, app previews, media controls and digest", "Now Playing",
        "Notifications Media", "modular.addon.notifications", NotificationsModuleService::class.java,
        NotificationsActivity::class.java, "notifications");

    fun component(corePackage: String) = ComponentName(corePackage, service.name)

    fun componentKey(corePackage: String) = "$corePackage/${service.name}"

    fun settingsIntent(corePackage: String): Intent = Intent().setClassName(corePackage, settings.name).apply {
        if (this@BuiltInHomeFeature == NOTIFICATIONS) putExtra(NotificationsActivity.EXTRA_SETUP, true)
    }

    private fun legacyPackage(corePackage: String): String =
        "io.github.alexanderwilhelmsenberg.modular.addon.$legacySuffix" +
            if (corePackage.endsWith(".debug")) ".debug" else ""

    fun matchesLegacy(component: String, providerId: String, signerKey: String, core: ModuleIdentity): Boolean {
        val legacyPackage = legacyPackage(core.packageName)
        return component == componentKey(legacyPackage) && providerId == this.providerId &&
            signerKey == ModuleIdentity(legacyPackage, core.signerSha256).key
    }

    companion object {
        fun forComponent(component: ComponentName, corePackage: String): BuiltInHomeFeature? =
            entries.firstOrNull { it.component(corePackage) == component }

        fun isLegacyPackage(packageName: String): Boolean =
            entries.any { it.legacyPackage("core") == packageName || it.legacyPackage("core.debug") == packageName }
    }
}
