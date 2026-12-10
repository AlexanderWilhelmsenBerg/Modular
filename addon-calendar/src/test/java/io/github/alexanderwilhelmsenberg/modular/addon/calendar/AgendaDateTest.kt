package io.github.alexanderwilhelmsenberg.modular.addon.calendar

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class AgendaDateTest {
    @Test fun allDayEventKeepsItsDateWestOfUtc() {
        val zone = ZoneId.of("America/Los_Angeles")
        val event = AgendaEvent(Instant.parse("2026-12-10T00:00:00Z").toEpochMilli(),
            Instant.parse("2026-12-11T00:00:00Z").toEpochMilli(), true, "Travel")
        assertEquals(LocalDate.of(2026, 12, 10), event.date(zone))
        assertEquals("All day", event.timeLabel(LocalDate.of(2026, 12, 10), zone))
        assertEquals(Instant.parse("2026-12-11T08:00:00Z").toEpochMilli(), event.effectiveEnd(zone))
    }

    @Test fun timedEventsUseCurrentDisplayZone() {
        val begin = Instant.parse("2026-12-10T01:00:00Z").toEpochMilli()
        val event = AgendaEvent(begin, begin + 60_000, false, "Review")
        assertEquals(LocalDate.of(2026, 12, 9), event.date(ZoneId.of("America/Los_Angeles")))
        assertEquals(LocalDate.of(2026, 12, 10), event.date(ZoneId.of("Europe/Oslo")))
    }
}
