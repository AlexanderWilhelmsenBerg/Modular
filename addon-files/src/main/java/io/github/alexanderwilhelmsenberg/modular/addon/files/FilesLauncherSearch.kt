package io.github.alexanderwilhelmsenberg.modular.addon.files

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import io.github.alexanderwilhelmsenberg.modular.addon.files.storage.Cancellation
import io.github.alexanderwilhelmsenberg.modular.addon.files.storage.FilesRepository
import io.github.alexanderwilhelmsenberg.modular.addon.files.storage.SearchFilter
import io.github.alexanderwilhelmsenberg.modular.addon.files.storage.StorageLocation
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
        val connections = repository.locations().filter { it.available }
        val selected = connections.filter { it.title.equals("Download", true) || it.title.equals("Downloads", true) }
        val phone = connections.filter { it.kind == StorageLocation.Kind.PHONE }
        val folders = selected.map { it.rootId } + if (phone.isEmpty()) emptyList() else
            repository.searchPage(phone.map { it.rootId }, SearchFilter("download", includeSubfolders = false),
                offset = 0, limit = 16, cancel = Cancellation(cancelled)).entries.filter {
                it.isDirectory && (it.name.equals("Download", true) || it.name.equals("Downloads", true))
            }.map { it.id }
        if (cancelled() || folders.isEmpty()) return emptyList()
        val response = repository.searchPage(folders.distinct(), SearchFilter(query, includeSubfolders = false),
            offset = 0, limit = 24, cancel = Cancellation(cancelled))
        if (cancelled()) return emptyList()
        return response.entries.asSequence().filter { it.readable && !it.name.startsWith('.') }.mapNotNull { entry ->
            val title = entry.name.filterNot(Char::isISOControl).take(140).trim()
            if (title.isEmpty()) null else Row(matches.put(entry.id), title)
        }.toList()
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
