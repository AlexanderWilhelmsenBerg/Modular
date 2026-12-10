package io.github.alexanderwilhelmsenberg.modular.backup

internal data class BackupProviderIdentity(
    val component: BackupComponent,
    val providerId: String,
    val signingDigests: Set<String>,
)

/** Destination inventory contains only the profiles explicitly mapped for this preview. */
internal data class BackupDestination(
    val mappedProfileIds: Set<String> = emptySet(),
    val apps: Set<BackupApp> = emptySet(),
    val providers: Set<BackupProviderIdentity> = emptySet(),
)

internal data class BackupRestorePreview(
    val createdAtEpochMillis: Long,
    val workspacePageCount: Int,
    val categoryCount: Int,
    val folderCount: Int,
    val widgetRebindCount: Int,
    val moduleReconnectCount: Int,
    val unmappedProfiles: List<BackupProfile>,
    val unavailableApps: List<BackupApp>,
    val unavailableModules: List<BackupModulePage>,
    val foldersNeedingRules: List<BackupFolder>,
)

/** A dry run over a validated file. No settings, Android bindings, or provider state are changed. */
internal fun previewBackupRestore(backup: PortableBackup, destination: BackupDestination): BackupRestorePreview =
    BackupRestorePreview(
        createdAtEpochMillis = backup.createdAtEpochMillis,
        workspacePageCount = 1 + backup.widgetPages.size + backup.modulePages.size,
        categoryCount = backup.categories.size,
        folderCount = backup.folders.size,
        widgetRebindCount = backup.widgets.size,
        moduleReconnectCount = backup.modulePages.size,
        unmappedProfiles = backup.profiles.filter { it.id !in destination.mappedProfileIds },
        unavailableApps = backup.referencedApps()
            .filterNot { it.profileId in destination.mappedProfileIds && it in destination.apps }
            .distinct()
            .toList(),
        unavailableModules = backup.modulePages.filter { page ->
            page.signingDigests.isEmpty() ||
                BackupProviderIdentity(page.component, page.providerId, page.signingDigests.toSet()) !in destination.providers
        },
        foldersNeedingRules = backup.folders.filter(BackupFolder::needsRules),
    )

internal fun PortableBackup.referencedApps(): Sequence<BackupApp> = sequence {
    for (membership in memberships) yield(membership.app)
    for (folder in folders) yieldAll(folder.apps)
    for (pin in mostUsed.pins) if (pin is BackupPin.App) yield(pin.app)
    for (presentation in appPresentation) yield(presentation.app)
    yieldAll(home.listeningApps)
    for (popup in popups) {
        if (popup.owner is BackupPopupOwner.App) yield(popup.owner.app)
        popup.items.forEach { yield(it.appReference()) }
    }
    for (slot in widgetSlots) {
        val owner = slot.popup
        if (owner is BackupPopupOwner.App) yield(owner.app)
    }
    when (val action = quickAction) {
        is BackupQuickAction.Item -> yield(action.item.appReference())
        is BackupQuickAction.Popup -> if (action.owner is BackupPopupOwner.App) yield(action.owner.app)
        else -> Unit
    }
}

private fun BackupPopupItem.appReference() = when (this) {
    is BackupPopupItem.App -> app
    is BackupPopupItem.Shortcut -> app
}
