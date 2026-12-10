package io.github.alexanderwilhelmsenberg.modular.addon.notifications

import java.time.LocalTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DigestPreferencesTest {
    @Test
    fun quietHoursCrossMidnight() {
        val preferences = DigestPreferences(true, 22 * 60, 7 * 60)
        assertTrue(preferences.isQuiet(LocalTime.of(22, 0)))
        assertTrue(preferences.isQuiet(LocalTime.of(6, 59)))
        assertFalse(preferences.isQuiet(LocalTime.of(7, 0)))
        assertFalse(preferences.isQuiet(LocalTime.NOON))
    }

    @Test
    fun sameDayAndEqualEndpoints() {
        val afternoon = DigestPreferences(true, 12 * 60 + 10, 14 * 60)
        assertFalse(afternoon.isQuiet(LocalTime.of(8, 0)))
        assertTrue(afternoon.isQuiet(LocalTime.of(13, 59)))
        assertFalse(afternoon.isQuiet(LocalTime.of(14, 0)))
        assertFalse(afternoon.isQuiet(LocalTime.of(12, 9)))
        assertTrue(afternoon.isQuiet(LocalTime.of(12, 10)))
        assertFalse(DigestPreferences(true, 11 * 60, 11 * 60).isQuiet(LocalTime.of(11, 0)))
    }
}
