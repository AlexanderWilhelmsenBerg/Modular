package io.github.alexanderwilhelmsenberg.modular.addon.files

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.SystemClock
import io.github.alexanderwilhelmsenberg.modular.addon.files.storage.Cancellation
import io.github.alexanderwilhelmsenberg.modular.addon.files.storage.FilesRepository
import io.github.alexanderwilhelmsenberg.modular.moduleapi.LauncherSearchContract.Row
import io.github.alexanderwilhelmsenberg.modular.modulesdk.LauncherSearchEndpoint
import io.github.alexanderwilhelmsenberg.modular.modulesdk.ModuleInstanceContext
import java.util.UUID

internal class FilesLauncherSearch(
    private val context: Context,
    instance: ModuleInstanceContext,
    private val repository: FilesRepository,
) : LauncherSearchEndpoint(instance) {
    private val matches = SearchDestinations()

    init { instance.onRevoke(matches::clear) }

    override fun actions() = listOf(
        Row("open", "Open Files", "storage file manager folders"),
        Row("downloads", "Search Downloads", "downloads files search documents", scope = true),
    )

    override fun query(scopeId: String, query: String, cancelled: () -> Boolean): List<Row> {
        if (scopeId != "downloads" || cancelled()) return emptyList()
        // The endpoint has authenticated Core. Files uses its own storage grants for I/O.
        val identity = Binder.clearCallingIdentity()
        val entries = try {
            repository.searchDownloads(query, Cancellation(cancelled))
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
        if (cancelled()) return emptyList()
        return entries.mapNotNull { entry ->
            val title = entry.name.filterNot(Char::isISOControl).take(140).trim()
            if (title.isEmpty()) null else Row(matches.put(entry.id), title)
        }
    }

    override fun open(actionId: String): PendingIntent? {
        val target = Intent(context, FilesActivity::class.java)
        if (actionId != "open") {
            val file = matches.take(actionId) ?: return null
            val token = filesSearchHandoffs.put(file)
            target.identifier = token
            target.putExtra(FILES_SEARCH_HANDOFF, token)
        }
        return PendingIntent.getActivity(context, 0, target,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
    }
}

internal const val FILES_SEARCH_HANDOFF = "modular.files.LauncherSearchHandoff"
internal val filesSearchHandoffs = SearchDestinations()

internal class SearchDestinations {
    private data class Entry(val fileId: String, val expires: Long)
    private val entries = linkedMapOf<String, Entry>()

    @Synchronized fun put(fileId: String): String {
        val now = SystemClock.elapsedRealtime()
        entries.entries.removeAll { it.value.expires <= now }
        if (entries.size >= 48) entries.remove(entries.keys.first())
        val token = UUID.randomUUID().toString()
        entries[token] = Entry(fileId, now + 120_000L)
        return token
    }

    @Synchronized fun take(token: String): String? = entries.remove(token)
        ?.takeIf { it.expires > SystemClock.elapsedRealtime() }?.fileId

    @Synchronized fun clear() { entries.clear() }
}
