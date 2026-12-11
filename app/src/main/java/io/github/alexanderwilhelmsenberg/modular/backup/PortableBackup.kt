package io.github.alexanderwilhelmsenberg.modular.backup

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Required
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

internal const val BACKUP_FORMAT = "modular-launcher-backup"
internal const val BACKUP_VERSION = 4

/** Versioned file format. These types deliberately contain no runtime or persisted store state. */
@Serializable
internal data class PortableBackup(
    @Required val format: String = BACKUP_FORMAT,
    @Required val version: Int = BACKUP_VERSION,
    val createdAtEpochMillis: Long,
    val profiles: List<BackupProfile>,
    val pageOrder: List<BackupPage>,
    val home: BackupHome = BackupHome(),
    val categoriesEnabled: Boolean = false,
    val categories: List<BackupCategory> = emptyList(),
    val memberships: List<BackupMembership> = emptyList(),
    val folders: List<BackupFolder> = emptyList(),
    val mostUsed: BackupMostUsed = BackupMostUsed(),
    val appPresentation: List<BackupAppPresentation> = emptyList(),
    val widgetPages: List<BackupNamedPage> = emptyList(),
    val modulePages: List<BackupModulePage> = emptyList(),
    val widgets: List<BackupWidget> = emptyList(),
    val appearance: BackupAppearance = BackupAppearance(),
    val popups: List<BackupPopup> = emptyList(),
    val quickAction: BackupQuickAction? = null,
    val widgetSlots: List<BackupWidgetSlot> = emptyList(),
)

@Serializable
internal data class BackupProfile(val id: String, val primary: Boolean = false)

@Serializable
internal data class BackupComponent(val packageName: String, val className: String)

@Serializable
internal data class BackupApp(val component: BackupComponent, val profileId: String)

@Serializable
internal sealed interface BackupPage {
    @Serializable @SerialName("home")
    data object Home : BackupPage

    @Serializable @SerialName("category")
    data class Category(val id: String) : BackupPage

    @Serializable @SerialName("widget")
    data class Widget(val id: String) : BackupPage

    @Serializable @SerialName("module")
    data class Module(val id: String) : BackupPage
}

@Serializable
internal data class BackupCategory(
    val id: String,
    val name: String,
    val enabled: Boolean = false,
    val showInAllApps: Boolean = true,
    val automatic: Boolean = false,
)

@Serializable
internal data class BackupMembership(val categoryId: String, val app: BackupApp, val include: Boolean)

@Serializable
internal enum class BackupFolderVisibility { ALWAYS, SMART, HIDDEN }

@Serializable
internal data class BackupFolder(
    val id: String,
    val name: String,
    val iconId: String = "folder",
    val apps: List<BackupApp> = emptyList(),
    val visibility: BackupFolderVisibility = BackupFolderVisibility.ALWAYS,
    val matchAll: Boolean = false,
    val showWhenSignalsUnknown: Boolean = true,
    val needsRules: Boolean = false,
)

@Serializable
internal sealed interface BackupPin {
    @Serializable @SerialName("app")
    data class App(val app: BackupApp) : BackupPin

    @Serializable @SerialName("folder")
    data class Folder(val id: String) : BackupPin
}

@Serializable
internal data class BackupMostUsed(
    val enabled: Boolean = false,
    val days: Int = 7,
    val suggestedCount: Int = 8,
    val pins: List<BackupPin> = emptyList(),
)

@Serializable
internal data class BackupAppPresentation(val app: BackupApp, val alias: String? = null, val hidden: Boolean = false)

@Serializable
internal enum class BackupHomeSection { CLOCK, WIDGETS, LISTENING }

@Serializable
internal enum class BackupHeadset { ANY, WIRED, USB, BLUETOOTH }

@OptIn(ExperimentalSerializationApi::class)
@Serializable
internal data class BackupHome(
    val showClock: Boolean = true,
    val showDate: Boolean = true,
    val showBattery: Boolean = false,
    val sectionOrder: List<BackupHomeSection> = BackupHomeSection.entries,
    val widgetAreaWidthPercent: Int = 100,
    val widgetMarginDp: Int = 16,
    val widgetGapDp: Int = 12,
    val gridColumnCount: Int = 4,
    val gridRowHeightDp: Int = 96,
    val listeningEnabled: Boolean = false,
    val listeningHeadset: BackupHeadset = BackupHeadset.ANY,
    val listeningApps: List<BackupApp> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val showHomeAlphabet: Boolean = true,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val homeHorizontalPaddingDp: Int = 0,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val homeVerticalPaddingDp: Int = 0,
) {
    val hasCustomHomeInsets: Boolean
        get() = !showHomeAlphabet || homeHorizontalPaddingDp != 0 || homeVerticalPaddingDp != 0
}

@Serializable
internal data class BackupNamedPage(val id: String, val name: String, val enabled: Boolean = true)

@Serializable
internal data class BackupModulePage(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val component: BackupComponent,
    val providerId: String,
    val signingDigests: List<String> = emptyList(),
)

@Serializable
internal data class BackupWidget(
    val page: BackupPage,
    val provider: BackupComponent,
    val profileId: String? = null,
    val heightDp: Int,
    val legacySpan: Int = 2,
    val paddingDp: Int = 0,
    val columnSpan: Int = 0,
    val rowSpan: Int = 0,
    val gridColumn: Int = -1,
    val gridRow: Int = -1,
    val placementId: String? = null,
)

@Serializable
internal data class BackupWidgetSlot(
    val id: String,
    val anchorId: String,
    val members: List<String>,
    val selected: String,
    val popup: BackupPopupOwner? = null,
)

@Serializable
internal enum class BackupTheme { LIGHT, DARK, AMOLED }

@Serializable
internal data class BackupAppearance(
    val theme: BackupTheme = BackupTheme.LIGHT,
    val useSystemWallpaper: Boolean = false,
    val wallpaperDimming: Int = 35,
    val showAppIcons: Boolean = true,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val themeStudio: io.github.alexanderwilhelmsenberg.modular.appearance.ThemeStudioBackup? = null,
)

@Serializable
internal sealed interface BackupPopupOwner {
    @Serializable @SerialName("app")
    data class App(val app: BackupApp) : BackupPopupOwner
    @Serializable @SerialName("folder")
    data class Folder(val id: String) : BackupPopupOwner
}

@Serializable
internal sealed interface BackupPopupItem {
    @Serializable @SerialName("app")
    data class App(val app: BackupApp) : BackupPopupItem
    @Serializable @SerialName("shortcut")
    data class Shortcut(val app: BackupApp, val id: String, val label: String) : BackupPopupItem
}

@Serializable
internal data class BackupPopup(val owner: BackupPopupOwner, val items: List<BackupPopupItem>)

@Serializable
internal sealed interface BackupQuickAction {
    @Serializable @SerialName("item")
    data class Item(val item: BackupPopupItem) : BackupQuickAction
    @Serializable @SerialName("popup")
    data class Popup(val owner: BackupPopupOwner) : BackupQuickAction
    @Serializable @SerialName("module")
    data class Module(val id: String) : BackupQuickAction
}
