package io.github.alexanderwilhelmsenberg.modular.addon.calendar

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
import java.time.LocalDate

class CalendarService : BaseModuleService() {
    override val descriptorJson: String by lazy {
        resources.openRawResource(R.raw.calendar_module_descriptor).bufferedReader().use { it.readText() }
    }

    override fun createCapability(context: ModuleInstanceContext, capabilityId: String): IBinder? {
        if (capabilityId != StandardCapabilities.WorkspaceGlance.wireValue) return null
        val agenda = AgendaRepository(this)
        return object : GlanceEndpoint(context) {
            override fun snapshot(): Snapshot {
                val settings = agenda.settings()
                if (!agenda.canRead() || settings.calendars.isEmpty()) {
                    return Snapshot(Kind.CALENDAR, State.SETUP_REQUIRED, "Agenda", "Choose calendars",
                        Icon.CALENDAR, listOf(Action("setup", "Set up", Icon.OPEN)))
                }
                val events = agenda.events(settings)
                    ?: return Snapshot(Kind.CALENDAR, State.UNAVAILABLE, "Agenda", "Calendar unavailable",
                        Icon.CALENDAR, listOf(Action("open", "Open", Icon.OPEN)))
                val next = events.firstOrNull()
                    ?: return Snapshot(Kind.CALENDAR, State.EMPTY, "Agenda",
                        "No upcoming events", Icon.CALENDAR, listOf(Action("open", "Open", Icon.OPEN)))
                return Snapshot(Kind.CALENDAR, State.READY, GlanceContract.compactText(next.title, 72).ifBlank { "Event" },
                    next.timeLabel(LocalDate.now()), Icon.CALENDAR, listOf(Action("open", "Open", Icon.OPEN)))
            }

            override fun perform(actionId: String): PendingIntent? {
                if (actionId != "setup" && actionId != "open") return null
                return glanceActivityIntent(this@CalendarService, 0,
                    Intent(this@CalendarService, CalendarActivity::class.java))
            }
        }
    }
}
