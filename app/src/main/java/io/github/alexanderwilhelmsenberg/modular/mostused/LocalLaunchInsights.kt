package io.github.alexanderwilhelmsenberg.modular.mostused

import io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp
import java.util.Locale

internal data class LaunchInsight(
    val app: LaunchableApp,
    val count: Long,
)

/** Projects only currently visible, launchable apps in the user's current Android profile. */
internal fun launchInsights(
    history: LocalMostUsedHistory,
    days: Int,
    apps: List<LaunchableApp>,
    profileSerial: Long,
): List<LaunchInsight> {
    val counts = history.launchCounts(days)
    return apps.asSequence()
        .filter { it.enabled && it.key.profileSerial == profileSerial }
        .distinctBy { it.key }
        .mapNotNull { app -> counts[app.key]?.let { LaunchInsight(app, it) } }
        .sortedWith(compareByDescending<LaunchInsight> { it.count }
            .thenBy { it.app.label.lowercase(Locale.ROOT) }
            .thenBy { it.app.key.stableId })
        .groupBy { it.app.key.packageName }.values
        .map { activities -> LaunchInsight(activities.first().app, activities.sumOf { it.count }) }
        .sortedWith(compareByDescending<LaunchInsight> { it.count }
            .thenBy { it.app.label.lowercase(Locale.ROOT) }
            .thenBy { it.app.key.stableId })
}
