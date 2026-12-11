package io.github.alexanderwilhelmsenberg.modular.addon.notifications

import java.time.DayOfWeek
import java.time.LocalDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DigestPreferencesTest {
    @Test
    fun existingDailyHoursApplyToDaysWithNoOverride() {
        val preferences = DigestPreferences(true, QuietHours(22 * 60, 7 * 60))
        assertTrue(preferences.isQuiet(LocalDateTime.of(2026, 12, 11, 22, 0)))
        assertTrue(preferences.isQuiet(LocalDateTime.of(2026, 12, 12, 6, 59)))
        assertFalse(preferences.isQuiet(LocalDateTime.of(2026, 12, 12, 7, 0)))
    }

    @Test
    fun sameDayStartsAreInclusiveAndEqualEndpointsAreEmpty() {
        val afternoon = DigestPreferences(true, QuietHours(12 * 60 + 10, 14 * 60))
        assertFalse(afternoon.isQuiet(LocalDateTime.of(2026, 12, 11, 12, 9)))
        assertTrue(afternoon.isQuiet(LocalDateTime.of(2026, 12, 11, 12, 10)))
        assertFalse(afternoon.isQuiet(LocalDateTime.of(2026, 12, 11, 14, 0)))
        val equal = DigestPreferences(true, QuietHours(11 * 60, 11 * 60))
        assertFalse(equal.isQuiet(LocalDateTime.of(2026, 12, 11, 11, 0)))
    }

    @Test
    fun anOvernightWindowBelongsToTheDayItStartsEvenWhenTheWeekWraps() {
        val off = QuietHours(22 * 60, 7 * 60, enabled = false)
        val schedule = DigestPreferences(true, off, mapOf(
            DayOfWeek.SUNDAY to QuietHours(23 * 60, 8 * 60),
            DayOfWeek.MONDAY to QuietHours(14 * 60, 16 * 60),
        ))
        assertFalse(schedule.isQuiet(LocalDateTime.of(2026, 12, 13, 7, 0)))
        assertTrue(schedule.isQuiet(LocalDateTime.of(2026, 12, 13, 23, 0)))
        assertTrue(schedule.isQuiet(LocalDateTime.of(2026, 12, 14, 7, 59)))
        assertFalse(schedule.isQuiet(LocalDateTime.of(2026, 12, 14, 8, 0)))
        assertTrue(schedule.isQuiet(LocalDateTime.of(2026, 12, 14, 14, 0)))
        assertFalse(schedule.isQuiet(LocalDateTime.of(2026, 12, 15, 7, 0)))
    }

    @Test
    fun aDayOffSuppressesOnlyItsOwnWindow() {
        val night = QuietHours(22 * 60, 7 * 60)
        val schedule = DigestPreferences(true, night, mapOf(DayOfWeek.SATURDAY to night.copy(enabled = false)))
        assertTrue(schedule.isQuiet(LocalDateTime.of(2026, 12, 12, 6, 59)))
        assertFalse(schedule.isQuiet(LocalDateTime.of(2026, 12, 12, 22, 0)))
        assertFalse(schedule.isQuiet(LocalDateTime.of(2026, 12, 13, 6, 59)))
        assertTrue(schedule.isQuiet(LocalDateTime.of(2026, 12, 13, 22, 0)))
    }
}
