package io.github.alexanderwilhelmsenberg.modular.backup

import io.github.alexanderwilhelmsenberg.modular.apps.AppCustomizations
import io.github.alexanderwilhelmsenberg.modular.apps.AppKey
import io.github.alexanderwilhelmsenberg.modular.mostused.MostUsedSettings
import io.github.alexanderwilhelmsenberg.modular.organization.BuiltInCategories
import io.github.alexanderwilhelmsenberg.modular.organization.CategoryDefinition
import io.github.alexanderwilhelmsenberg.modular.organization.FolderDefinition
import io.github.alexanderwilhelmsenberg.modular.organization.FolderMatchMode
import io.github.alexanderwilhelmsenberg.modular.organization.FolderPlacement
import io.github.alexanderwilhelmsenberg.modular.organization.FolderVisibilityMode
import io.github.alexanderwilhelmsenberg.modular.organization.HeadsetKind
import io.github.alexanderwilhelmsenberg.modular.organization.HomePageId
import io.github.alexanderwilhelmsenberg.modular.organization.HomePinRef
import io.github.alexanderwilhelmsenberg.modular.organization.MembershipKey
import io.github.alexanderwilhelmsenberg.modular.organization.MembershipOverride
import io.github.alexanderwilhelmsenberg.modular.organization.ModuleHomePage
import io.github.alexanderwilhelmsenberg.modular.organization.PopupOwner
import io.github.alexanderwilhelmsenberg.modular.organization.PopupItem
import io.github.alexanderwilhelmsenberg.modular.organization.LauncherPopup
import io.github.alexanderwilhelmsenberg.modular.organization.LauncherShortcut
import io.github.alexanderwilhelmsenberg.modular.organization.QuickAction
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationSnapshot
import io.github.alexanderwilhelmsenberg.modular.organization.UnknownFallback
import io.github.alexanderwilhelmsenberg.modular.workspace.ListeningPreferences
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspacePage
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspacePageId
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspacePreferences
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspaceSection
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspaceWidget
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspaceWidgetSlot
import io.github.alexanderwilhelmsenberg.modular.workspace.legacyWidgetPlacementId

internal fun captureBackupLayout(
    snapshot: OrganizationSnapshot,
    mostUsed: MostUsedSettings,
    customizations: AppCustomizations,
    appearance: BackupAppearance,
    primarySerial: Long,
    createdAt: Long,
    widgetProfile: (WorkspaceWidget) -> Long?,
): PortableBackup {
    val profiles = linkedMapOf(primarySerial to BackupProfile("personal", primary = true))
    fun profile(serial: Long): String = profiles.getOrPut(serial) { BackupProfile("profile-${profiles.size}") }.id
    fun app(key: AppKey) = BackupApp(BackupComponent(key.packageName, key.activityName), profile(key.profileSerial))
    val memberships = snapshot.overrides.map { (key, override) ->
        BackupMembership(key.categoryId, app(key.appKey), override == MembershipOverride.INCLUDE)
    }
    val folders = snapshot.folders.map {
        BackupFolder(it.id, it.name, it.iconId, it.members.map(::app),
            BackupFolderVisibility.valueOf(it.visibilityMode.name), it.matchMode == FolderMatchMode.ALL,
            it.unknownFallback == UnknownFallback.SHOW, it.conditionIds.isNotEmpty() || it.rulesNeedReconnect)
    }
    val pins = snapshot.pins.map {
        when (it) {
            is HomePinRef.App -> BackupPin.App(app(it.key))
            is HomePinRef.Folder -> BackupPin.Folder(it.id)
        }
    }
    val presentation = (customizations.labels.keys + customizations.hidden).map { id ->
        val serial = id.substringBefore(':').toLong()
        val component = splitComponent(id.substringAfter(':'))
        BackupAppPresentation(BackupApp(component, profile(serial)), customizations.labels[id], id in customizations.hidden)
    }
    val preferences = snapshot.workspacePreferences
    val listening = snapshot.listeningPreferences
    val home = BackupHome(preferences.showClock, preferences.showDate, preferences.showBattery,
        preferences.sectionOrder.filterNot { it == WorkspaceSection.MOST_USED }.map { BackupHomeSection.valueOf(it.name) },
        preferences.widgetAreaWidthPercent, preferences.widgetMarginDp, preferences.widgetGapDp,
        preferences.gridColumnCount, preferences.gridRowHeightDp, listening.enabled,
        BackupHeadset.valueOf(listening.kind.name), listening.apps.map(::app),
        preferences.showHomeAlphabet, preferences.homeHorizontalPaddingDp, preferences.homeVerticalPaddingDp)
    val widgets = snapshot.widgets.map {
        val page = if (it.pageId == WorkspacePageId.HOME) BackupPage.Home
            else BackupPage.Widget(it.pageId.removePrefix(WorkspacePageId.WIDGET_PREFIX))
        BackupWidget(page, splitComponent(it.provider), widgetProfile(it)?.takeIf { serial -> serial >= 0 }?.let(::profile),
            it.heightDp, it.span, it.paddingDp, it.columnSpan, it.rowSpan, it.gridColumn, it.gridRow,
            it.placementId)
    }
    fun owner(value: PopupOwner): BackupPopupOwner = when (value) {
        is PopupOwner.App -> BackupPopupOwner.App(app(value.key))
        is PopupOwner.Folder -> BackupPopupOwner.Folder(value.id)
    }
    fun item(value: PopupItem): BackupPopupItem = when (value) {
        is PopupItem.App -> BackupPopupItem.App(app(value.key))
        is PopupItem.Shortcut -> BackupPopupItem.Shortcut(app(value.value.app), value.value.id, value.value.lastLabel)
    }
    val popups = snapshot.popups.map { BackupPopup(owner(it.owner), it.items.map(::item)) }
    val quickAction = when (val action = snapshot.quickAction) {
        null -> null
        is QuickAction.Item -> BackupQuickAction.Item(item(action.item))
        is QuickAction.Popup -> BackupQuickAction.Popup(owner(action.owner))
        is QuickAction.Module -> BackupQuickAction.Module(action.placementId)
    }
    return PortableBackup(version = if (home.hasCustomHomeInsets) BACKUP_VERSION else 3,
        createdAtEpochMillis = createdAt, profiles = profiles.values.toList(),
        pageOrder = snapshot.pageOrder.map {
            when (it) {
                HomePageId.Home -> BackupPage.Home
                is HomePageId.Category -> BackupPage.Category(it.id)
                is HomePageId.Widget -> BackupPage.Widget(it.id)
                is HomePageId.Module -> BackupPage.Module(it.placementId)
            }
        },
        home = home, categoriesEnabled = snapshot.categoriesEnabled,
        categories = snapshot.categories.map { BackupCategory(it.id, it.name, it.enabled, it.showOnHome, it.automatic) },
        memberships = memberships, folders = folders, mostUsed = BackupMostUsed(mostUsed.enabled, mostUsed.days,
            mostUsed.suggestedCount, pins), appPresentation = presentation,
        widgetPages = snapshot.workspacePages.map { BackupNamedPage(it.id, it.name, it.enabled) },
        modulePages = snapshot.modulePages.map {
            BackupModulePage(it.placementId, it.name, it.enabled, splitComponent(it.component), it.providerId,
                it.signerKey.substringAfter('|', "").split(',').filter(String::isNotEmpty))
        },
        widgets = widgets, appearance = appearance, popups = popups, quickAction = quickAction,
        widgetSlots = snapshot.widgetSlots.map {
            BackupWidgetSlot(it.id, it.anchorId, it.members, it.selected, it.popup?.let(::owner))
        })
}

internal data class RestoredBackupLayout(val organization: OrganizationSnapshot, val customizations: AppCustomizations)

internal fun restoreBackupLayout(
    backup: PortableBackup,
    profileMap: Map<String, Long>,
): RestoredBackupLayout {
    fun app(value: BackupApp): AppKey? = profileMap[value.profileId]?.let {
        AppKey(value.component.packageName, value.component.className, it)
    }
    fun owner(value: BackupPopupOwner): PopupOwner? = when (value) {
        is BackupPopupOwner.App -> app(value.app)?.let(PopupOwner::App)
        is BackupPopupOwner.Folder -> PopupOwner.Folder(value.id)
    }
    fun item(value: BackupPopupItem): PopupItem? = when (value) {
        is BackupPopupItem.App -> app(value.app)?.let(PopupItem::App)
        is BackupPopupItem.Shortcut -> app(value.app)?.let {
            PopupItem.Shortcut(LauncherShortcut(it, value.id, value.label))
        }
    }
    val pins = backup.mostUsed.pins.mapNotNull {
        when (it) {
            is BackupPin.App -> app(it.app)?.let(HomePinRef::App)
            is BackupPin.Folder -> HomePinRef.Folder(it.id)
        }
    }
    val pinnedFolders = pins.filterIsInstance<HomePinRef.Folder>().map { it.id }.toSet()
    val overrides = backup.memberships.mapNotNull {
        val key = app(it.app) ?: return@mapNotNull null
        MembershipKey(it.categoryId, key) to if (it.include) MembershipOverride.INCLUDE else MembershipOverride.EXCLUDE
    }.toMap()
    val savedCategories = backup.categories.map {
        CategoryDefinition(it.id, it.name, it.enabled, it.showInAllApps, it.automatic)
    }
    val missingBuiltIns = BuiltInCategories.defaults.filterNot { builtIn -> savedCategories.any { it.id == builtIn.id } }
    val home = backup.home
    val presentation = backup.appPresentation.mapNotNull { item -> app(item.app)?.stableId?.let { it to item } }
    val unavailablePopupWidgets = backup.widgetSlots
        .filter { it.popup != null && owner(it.popup) == null }.flatMapTo(HashSet()) { it.members }
    return RestoredBackupLayout(
        organization = OrganizationSnapshot(
            categoriesEnabled = backup.categoriesEnabled,
            categories = savedCategories + missingBuiltIns,
            pageOrder = backup.pageOrder.map {
                when (it) {
                    BackupPage.Home -> HomePageId.Home
                    is BackupPage.Category -> HomePageId.Category(it.id)
                    is BackupPage.Widget -> HomePageId.Widget(it.id)
                    is BackupPage.Module -> HomePageId.Module(it.id)
                }
            } + missingBuiltIns.map { HomePageId.Category(it.id) },
            folders = backup.folders.map {
                FolderDefinition(it.id, it.name, it.apps.mapNotNull(::app),
                    if (it.id in pinnedFolders) FolderPlacement.MOST_USED else FolderPlacement.APP_LIST,
                    FolderVisibilityMode.valueOf(it.visibility.name),
                    if (it.matchAll) FolderMatchMode.ALL else FolderMatchMode.ANY,
                    if (it.showWhenSignalsUnknown) UnknownFallback.SHOW else UnknownFallback.HIDE,
                    iconId = it.iconId, rulesNeedReconnect = it.needsRules)
            },
            overrides = overrides, membershipTokens = overrides.mapValues { 1L }, pins = pins, pinsMigrated = true,
            workspacePages = backup.widgetPages.map { WorkspacePage(it.id, it.name, it.enabled) },
            modulePages = backup.modulePages.map {
                val signer = if (it.signingDigests.isEmpty()) "" else
                    it.component.packageName + "|" + it.signingDigests.sorted().joinToString(",")
                ModuleHomePage(it.component.flattened(), it.providerId, it.name, it.enabled, signer, it.id)
            },
            workspacePreferences = WorkspacePreferences(home.showClock, home.showDate, home.showBattery,
                home.sectionOrder.map { WorkspaceSection.valueOf(it.name) } + WorkspaceSection.MOST_USED,
                home.widgetAreaWidthPercent, home.widgetMarginDp, home.widgetGapDp, home.gridColumnCount, home.gridRowHeightDp,
                home.showHomeAlphabet, home.homeHorizontalPaddingDp, home.homeVerticalPaddingDp),
            widgets = backup.widgets.mapIndexedNotNull { index, widget ->
                if (widget.placementId in unavailablePopupWidgets) return@mapIndexedNotNull null
                val page = when (val target = widget.page) {
                    BackupPage.Home -> WorkspacePageId.HOME
                    is BackupPage.Widget -> WorkspacePageId.widget(target.id)
                    else -> error("Invalid widget page")
                }
                WorkspaceWidget(-1 - index, page, widget.provider.flattened(), widget.heightDp,
                    span = widget.legacySpan, paddingDp = widget.paddingDp, columnSpan = widget.columnSpan,
                    rowSpan = widget.rowSpan, gridColumn = widget.gridColumn, gridRow = widget.gridRow,
                    restoreProfileSerial = profileMap[widget.profileId ?: backup.profiles.single { it.primary }.id] ?: -1L,
                    placementId = widget.placementId ?: legacyWidgetPlacementId(-1 - index))
            },
            widgetSlots = backup.widgetSlots.mapNotNull { slot ->
                val popup = slot.popup?.let { owner(it) ?: return@mapNotNull null }
                WorkspaceWidgetSlot(slot.id, slot.anchorId, slot.members, slot.selected, popup)
            },
            listeningPreferences = ListeningPreferences(home.listeningEnabled, HeadsetKind.valueOf(home.listeningHeadset.name),
                home.listeningApps.mapNotNull(::app)),
            popups = backup.popups.mapNotNull {
                val mappedOwner = owner(it.owner) ?: return@mapNotNull null
                val items = it.items.mapNotNull(::item)
                if (items.isEmpty()) null else LauncherPopup(mappedOwner, items)
            },
            quickAction = when (val action = backup.quickAction) {
                null -> null
                is BackupQuickAction.Item -> item(action.item)?.let(QuickAction::Item)
                is BackupQuickAction.Popup -> owner(action.owner)?.let(QuickAction::Popup)
                is BackupQuickAction.Module -> QuickAction.Module(action.id)
            },
        ),
        customizations = AppCustomizations(
            labels = presentation.mapNotNull { (id, item) -> item.alias?.let { id to it } }.toMap(),
            hidden = presentation.filter { it.second.hidden }.mapTo(mutableSetOf()) { it.first },
        ),
    )
}

internal fun BackupComponent.flattened() = "$packageName/$className"

private fun splitComponent(value: String): BackupComponent {
    val packageName = value.substringBefore('/')
    val className = value.substringAfter('/', "")
    require(packageName.isNotEmpty() && className.isNotEmpty()) { "Invalid saved component" }
    return BackupComponent(packageName, className)
}
