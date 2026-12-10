package io.github.alexanderwilhelmsenberg.modular.mostused

import io.github.alexanderwilhelmsenberg.modular.apps.AppKey
import io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalLaunchInsightsTest {
    private val home = AppKey("com.example.notes", "Main", 10)
    private val shortcut = AppKey("com.example.notes", "Editor", 10)
    private val hidden = AppKey("com.example.hidden", "Main", 10)
    private val paused = AppKey("com.example.paused", "Main", 10)
    private val otherProfile = home.copy(profileSerial = 20)

    @Test fun countsCurrentAndPriorUtcDaysWithoutIncludingFutureOrExpiredLaunches() {
        val history = LocalMostUsedHistory(
            mapOf((home to 31L) to 50, (home to 30L) to 1, (home to 24L) to 2,
                (home to 23L) to 3, (home to 0L) to 7), { 30 * DAY_MILLIS },
        )

        assertEquals(mapOf(home to 1L), history.launchCounts(1))
        assertEquals(mapOf(home to 3L), history.launchCounts(7))
        assertEquals(mapOf(home to 6L), history.launchCounts(30))
    }

    @Test fun groupsActivitiesAndRespectsVisibilityAndProfileBoundaries() {
        val history = LocalMostUsedHistory(
            mapOf((hidden to 0L) to 10, (home to 0L) to 2, (shortcut to 0L) to 1,
                (paused to 0L) to 6, (otherProfile to 0L) to 5), { 0L },
        )
        val visible = listOf(
            app(home, "Notes"), app(shortcut, "Notes editor"), app(home, "Notes"),
            app(paused, "Paused", enabled = false), app(otherProfile, "Work Notes"),
        )

        assertEquals(listOf(LaunchInsight(app(home, "Notes"), 3)), launchInsights(history, 7, visible, 10))
        assertEquals(listOf(LaunchInsight(app(otherProfile, "Work Notes"), 5)),
            launchInsights(history, 7, visible, 20))
    }

    @Test fun largeRetainedCountsDoNotOverflow() {
        val history = LocalMostUsedHistory(mapOf((home to 0L) to Int.MAX_VALUE,
            (home to 1L) to Int.MAX_VALUE), { DAY_MILLIS })

        assertEquals(mapOf(home to 2L * Int.MAX_VALUE), history.launchCounts(7))
    }

    private fun app(key: AppKey, label: String, enabled: Boolean = true) =
        LaunchableApp(key, label, 0, enabled, null)

    private companion object { const val DAY_MILLIS = 86_400_000L }
}
