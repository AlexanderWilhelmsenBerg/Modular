package io.github.alexanderwilhelmsenberg.modular.addon.weather

import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Icon
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherForecastTest {
    @Test fun picksCurrentForecastAndMarksExpiredCache() {
        val now = Instant.parse("2026-12-10T12:30:00Z")
        val previous = ForecastPoint(now.minusSeconds(1_800), 0.0, "snow_day")
        val next = ForecastPoint(now.plusSeconds(1_800), 3.0, "cloudy")
        val forecast = WeatherForecast("59.0000,10.0000", now.toEpochMilli() - 500L,
            now.toEpochMilli() + 500L, null, listOf(previous, next))
        assertEquals(previous, forecast.current(now))
        assertFalse(forecast.stale(now.toEpochMilli()))
        assertTrue(forecast.stale(now.toEpochMilli() + 500L))
        assertNull(forecast.current(now.plusSeconds(10_800)))
        assertEquals(Icon.SNOW, previous.icon)
        assertEquals("32°F", previous.temperature(true))
    }

    @Test fun locationKeyUsesAtMostFourDecimalsAndAgeIsShown() {
        assertEquals("59.1235,10.0000", WeatherPlace("Oslo", 59.123456, 10.0).key)
        assertEquals("59m", ageLabel(0, 59 * 60_000L))
        assertEquals("1h", ageLabel(0, 60 * 60_000L))
    }
}
