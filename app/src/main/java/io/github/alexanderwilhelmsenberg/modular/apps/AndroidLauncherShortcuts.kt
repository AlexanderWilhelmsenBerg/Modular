package io.github.alexanderwilhelmsenberg.modular.apps

import android.content.Context
import android.content.pm.LauncherApps
import android.os.UserHandle
import android.os.UserManager
import io.github.alexanderwilhelmsenberg.modular.organization.LauncherShortcut
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationSnapshot
import io.github.alexanderwilhelmsenberg.modular.organization.PopupItem
import io.github.alexanderwilhelmsenberg.modular.organization.QuickAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class AndroidLauncherShortcuts(context: Context) {
    private val launcher = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)

    suspend fun list(app: AppKey): List<LauncherShortcut> = withContext(Dispatchers.IO) {
        runCatching {
            val profile = profile(app) ?: return@runCatching emptyList()
            val query = LauncherApps.ShortcutQuery().setPackage(app.packageName).setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
            )
            launcher.getShortcuts(query, profile).orEmpty().asSequence()
                .filter { it.isEnabled && (it.activity == null || it.activity.className == app.activityName) }
                .filter { it.id.length in 1..256 && it.id.none(Char::isISOControl) }
                .map {
                    val label = it.shortLabel.toString().filterNot(Char::isISOControl).take(160).trim()
                    LauncherShortcut(app, it.id, label.ifBlank { "Shortcut" })
                }.distinctBy { it.id }.sortedBy { it.lastLabel }.take(24).toList()
        }.getOrDefault(emptyList())
    }

    suspend fun launch(shortcut: LauncherShortcut): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val profile = profile(shortcut.app) ?: return@runCatching false
            launcher.startShortcut(shortcut.app.packageName, shortcut.id, null, null, profile)
            true
        }.getOrDefault(false)
    }

    /**
     * Android pinning replaces all of this launcher's pinned IDs for the package and profile.
     * Resolve the complete current set, including shortcuts shared by more than one pop-up.
     */
    suspend fun sync(before: OrganizationSnapshot, after: OrganizationSnapshot) = withContext(Dispatchers.IO) {
        val old = before.shortcutPins()
        val next = after.shortcutPins()
        for (key in old.keys + next.keys) {
            val wanted = next[key].orEmpty()
            if (wanted == old[key].orEmpty()) continue
            runCatching {
                val app = wanted.firstOrNull()?.app ?: old[key]?.firstOrNull()?.app ?: return@runCatching
                val profile = profile(app) ?: return@runCatching
                val query = LauncherApps.ShortcutQuery().setPackage(app.packageName).setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
                )
                val available = launcher.getShortcuts(query, profile).orEmpty().mapTo(HashSet()) { it.id }
                launcher.pinShortcuts(app.packageName, wanted.map { it.id }.distinct().filter { it in available }, profile)
            }
        }
    }

    private fun profile(app: AppKey): UserHandle? {
        if (!launcher.hasShortcutHostPermission()) return null
        val profile = users.getUserForSerialNumber(app.profileSerial) ?: return null
        return profile.takeIf { it in launcher.profiles && !users.isQuietModeEnabled(it) }
    }

    private fun OrganizationSnapshot.shortcutPins(): Map<Pair<String, Long>, List<LauncherShortcut>> {
        val quick = (quickAction as? QuickAction.Item)?.item
        return (popups.flatMap { it.items } + listOfNotNull(quick)).filterIsInstance<PopupItem.Shortcut>()
            .map { it.value }.groupBy { it.app.packageName to it.app.profileSerial }
    }
}
