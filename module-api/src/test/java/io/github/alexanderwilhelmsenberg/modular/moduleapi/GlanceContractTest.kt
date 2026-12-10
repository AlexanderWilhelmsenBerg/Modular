package io.github.alexanderwilhelmsenberg.modular.moduleapi

import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Action
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Icon
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Kind
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Snapshot
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GlanceContractTest {
    private val snapshot = Snapshot(Kind.CALENDAR, State.READY, "Review", "14:00", Icon.CALENDAR,
        listOf(Action("event-1", "Open", Icon.OPEN)))

    @Test fun preservesAvailabilityTextAndOpaqueActions() {
        for (state in State.entries) {
            val value = snapshot.copy(state = state)
            assertEquals(value, GlanceContract.decode(GlanceContract.encode(value)))
        }
    }

    @Test fun rejectsUnboundedInvalidAndDuplicatedValues() {
        assertThrows(IllegalArgumentException::class.java) { GlanceContract.encode(snapshot.copy(title = "x".repeat(161))) }
        assertThrows(IllegalArgumentException::class.java) { GlanceContract.encode(snapshot.copy(subtitle = "Hidden\u202e")) }
        assertThrows(IllegalArgumentException::class.java) { GlanceContract.encode(snapshot.copy(actions = snapshot.actions + snapshot.actions)) }
        assertThrows(IllegalArgumentException::class.java) { GlanceContract.encode(snapshot.copy(refreshAfterMillis = 1L)) }
        assertThrows(IllegalArgumentException::class.java) { GlanceContract.decode(GlanceContract.encode(snapshot).replace("\"CALENDAR\"", "\"UNKNOWN\"")) }
    }

    @Test fun compactsProviderTextWithoutSplittingASurrogatePair() {
        assertEquals("Five lines", GlanceContract.compactText(" Five\r\n\u202elines "))
        assertEquals("😀", GlanceContract.compactText("😀x", 1))
    }
}
