package io.github.alexanderwilhelmsenberg.modular.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.foundation.combinedClickable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.alexanderwilhelmsenberg.modular.R
import io.github.alexanderwilhelmsenberg.modular.capabilities.LauncherSearchClient
import io.github.alexanderwilhelmsenberg.modular.capabilities.CapabilityRoute
import io.github.alexanderwilhelmsenberg.modular.capabilities.LauncherNotificationsClient
import io.github.alexanderwilhelmsenberg.modular.moduleapi.NotificationPreviewContract
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.alexanderwilhelmsenberg.modular.capabilities.LauncherSearchSource
import io.github.alexanderwilhelmsenberg.modular.capabilities.ProviderSearchAction
import io.github.alexanderwilhelmsenberg.modular.moduleapi.LauncherSearchContract
import android.os.SystemClock
import kotlinx.coroutines.delay
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.alexanderwilhelmsenberg.modular.apps.*
import io.github.alexanderwilhelmsenberg.modular.appearance.WallpaperHomeScrim
import io.github.alexanderwilhelmsenberg.modular.organization.*
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspaceWidget
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspaceWidgetSlot
import io.github.alexanderwilhelmsenberg.modular.workspace.WidgetGridCell
import io.github.alexanderwilhelmsenberg.modular.widgets.WidgetLayoutLimits
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Organization supplies projections and transient UI; Home retains its list/search/rail implementation. */
@Composable
internal fun OrganizationHomeScreen(
    catalog: AppCatalog,
    runtime: OrganizationRuntime,
    snapshot: OrganizationSnapshot,
    mostUsedEnabled: Boolean,
    hiddenKeys: Set<AppKey>,
    sorterController: MegaSorterController?,
    onExitSorter: () -> Unit,
    onStartSorter: (String?, String?) -> Unit,
    onLaunch: (LaunchableApp) -> Unit,
    onRefresh: () -> Unit,
    onMakeDefault: () -> Unit,
    onOpenSettings: () -> Unit,
    showMakeDefault: Boolean = true,
    listState: LazyListState = rememberLazyListState(),
    orderedApps: List<LaunchableApp>? = null,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    searchScores: Map<AppKey, Double> = emptyMap(),
    contactsSearch: AndroidContactSearch? = null,
    searchProvider: LauncherSearchClient? = null,
    searchSources: List<LauncherSearchSource> = emptyList(),
    searchActions: List<ProviderSearchAction> = emptyList(),
    onScopedSearchChanged: (Boolean) -> Unit = {},
    onOpenSettingsPage: (SettingsPage) -> Unit = { onOpenSettings() },
    onWebSearch: ((String) -> Unit)? = null,
    shortcuts: AndroidLauncherShortcuts? = null,
    shortcutHost: Boolean = false,
    trailingPopupAccess: Boolean = false,
    notificationClient: LauncherNotificationsClient? = null,
    notificationRoute: CapabilityRoute? = null,
    notificationProfile: Long = -1L,
    showAppIcons: Boolean = true,
    wallpaperMode: Boolean = false,
    wallpaperDimmingPercent: Int = 35,
    featuredApps: List<LaunchableApp>? = null,
    pinnedAppKeys: Set<AppKey> = emptySet(),
    featuredMessage: String? = null,
    onOpenFeaturedSettings: (() -> Unit)? = null,
    featuredNeedsPermission: Boolean = false,
    onOpenFeaturedManagement: (() -> Unit)? = null,
    onPinApp: ((LaunchableApp, Boolean) -> Unit)? = null,
    onAppInfo: ((LaunchableApp) -> Unit)? = null,
    onUninstallApp: ((LaunchableApp) -> Unit)? = null,
    onRenameApp: ((LaunchableApp) -> Unit)? = null,
    onHideApp: ((LaunchableApp) -> Unit)? = null,
    alphabeticalSections: Boolean = true,
    homeResetToken: Int = 0,
    workspaceMode: Boolean = false,
    widgetContent: @Composable (WorkspaceWidget, () -> Unit) -> Unit = { _, _ -> },
    canFitHalfWidget: (WorkspaceWidget, Int) -> Boolean = { _, _ -> true },
    widgetLayoutLimits: (WorkspaceWidget) -> WidgetLayoutLimits? = { null },
    widgetLabel: (WorkspaceWidget) -> String = { it.provider.substringBefore('/') },
    onAddStackMember: (WorkspaceWidget) -> Unit = {},
    onAddPopupWidget: (PopupOwner) -> Unit = {},
    onSelectWidgetSlotMember: (String, String) -> Unit = { _, _ -> },
    previewWidgetUnstack: (WorkspaceWidgetSlot) -> List<WidgetGridCell> = { emptyList() },
    onSaveWidgetSlot: suspend (WorkspaceWidgetSlot, List<String>, Boolean) -> Result<Unit> =
        { _, _, _ -> Result.failure(IllegalStateException("Widget editing is unavailable")) },
    onSaveWidgetGrid: suspend (Int, Int, Int, Int, Int) -> Result<Unit> = { _, _, _, _, _ -> Result.success(Unit) },
    onRemoveWidget: suspend (Int) -> Result<Unit> = {
        Result.failure(IllegalStateException("Widget removal is unavailable"))
    },
    onWidgetSurfaceVisible: (Boolean) -> Unit = {},
    onVisibleGlancePage: (String?) -> Unit = {},
    glanceContent: @Composable (String, Boolean) -> Unit = { _, _ -> },
    onAddWidget: (String) -> Unit = {},
    onEditWorkspace: (String) -> Unit = {},
    onOpenWorkspaceAdvanced: (String) -> Unit = onEditWorkspace,
    listeningApps: List<LaunchableApp> = emptyList(),
    modulePageContent: @Composable (String, Boolean, (Boolean) -> Unit, (String) -> Unit) -> Unit = { _, _, _, _ -> },
    onActiveModuleChanged: (String?) -> Unit = {},
    drawerPreferences: DrawerPreferences = DrawerPreferences(),
    drawerHinge: DrawerHinge? = null,
    onKeyboardHandler: (((KeyEvent) -> Boolean)?) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val neutralFocusRequester = remember { FocusRequester() }
    val workspaceFocusManager = LocalFocusManager.current
    var homeFocusRequest by remember { mutableIntStateOf(0) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val configuration = LocalConfiguration.current
    val quickInline = configuration.screenWidthDp >= 360 && density.fontScale <= 1.3f
    var sorterHeaderHeight by remember { mutableIntStateOf(0) }
    val statuses by runtime.signals.statuses.collectAsState()
    var retainedVisibility by remember { mutableStateOf(statuses.mapValues { it.value.eligible }) }
    var folderPressed by remember { mutableStateOf(false) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var editingFolderId by remember { mutableStateOf<String?>(null) }
    var organizeApp by remember { mutableStateOf<LaunchableApp?>(null) }
    var folderAction by remember { mutableStateOf<Pair<String, LaunchableApp>?>(null) }
    var editingSearch by remember { mutableStateOf(false) }
    var editingWidgetGrid by remember { mutableStateOf(false) }
    var setupSorter by remember { mutableStateOf(false) }
    var categoryMembers by remember { mutableStateOf<String?>(null) }
    var pageName by rememberSaveable { mutableStateOf("home") }
    LaunchedEffect(homeFocusRequest, pageName) {
        if (homeFocusRequest > 0 && pageName == "home") {
            workspaceFocusManager.clearFocus(force = true)
            neutralFocusRequester.requestFocus()
        }
    }
    LaunchedEffect(pageName, workspaceMode) {
        onActiveModuleChanged(pageName.removePrefix("module:")
            .takeIf { workspaceMode && pageName.startsWith("module:") })
    }
    DisposableEffect(Unit) { onDispose { onActiveModuleChanged(null) } }
    var drawerPageName by rememberSaveable { mutableStateOf("home") }
    var savedAppsOpen by rememberSaveable { mutableStateOf(false) }
    val vertical = remember { WorkspaceVerticalState(savedAppsOpen) }
    var observedWorkspaceResetToken by rememberSaveable { mutableIntStateOf(homeResetToken) }
    var viewportHeight by remember { mutableIntStateOf(0) }
    var workspaceTopPx by remember { mutableIntStateOf(0) }
    val horizontalHinge = drawerHinge?.takeUnless { it.vertical }
    val paneInsets = with(density) {
        drawerVerticalInsets(viewportHeight.toDp(),
            horizontalHinge?.let { (it.topPx - workspaceTopPx).toDp() },
            horizontalHinge?.let { (it.bottomPx - workspaceTopPx).toDp() })
    }
    var pointerActive by remember { mutableStateOf(false) }
    var routeDragToHome by remember { mutableStateOf(false) }
    var routeDragToApps by remember { mutableStateOf(false) }
    var transitionJob by remember { mutableStateOf<Job?>(null) }
    var railJump by remember { mutableStateOf<String?>(null) }
    var selectedRailSection by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedRailPage by rememberSaveable { mutableStateOf("home") }
    var railJumpPage by remember { mutableStateOf<HomePageId>(HomePageId.Home) }
    var railJumpSerial by remember { mutableIntStateOf(0) }
    var requestedPage by remember { mutableStateOf<HomePageId?>(null) }
    var pageRequestSerial by remember { mutableIntStateOf(0) }
    var requestedDrawerPage by remember { mutableStateOf<HomePageId?>(null) }
    var drawerRequestSerial by remember { mutableIntStateOf(0) }
    var providerScope by remember { mutableStateOf<ProviderSearchAction?>(null) }
    val scopedSearchCallback by rememberUpdatedState(onScopedSearchChanged)
    SideEffect { scopedSearchCallback(providerScope != null) }
    DisposableEffect(Unit) { onDispose { scopedSearchCallback(false) } }
    val searchVisible = workspaceMode && (searchQuery.isNotBlank() || providerScope != null) && sorterController == null
    var activeWorkspaceList by remember { mutableStateOf<LazyListState?>(null) }
    var activeDrawerList by remember { mutableStateOf<LazyListState?>(null) }
    var moduleInteractionActive by remember { mutableStateOf(false) }
    val homeWorkspaceList = rememberLazyListState()
    var retainedListeningApps by remember { mutableStateOf(listeningApps) }
    val workspacePage = pageName == "home" || pageName.startsWith("widget:") || pageName.startsWith("module:")
    var showAppPopup by remember { mutableStateOf<PopupOwner.App?>(null) }
    val popupWidgetVisible = snapshot.widgetSlots.any { slot ->
        val owner = slot.popup
        owner != null && (owner == showAppPopup || owner is PopupOwner.Folder && owner.id == openFolderId)
    }
    val widgetSurfaceVisible = workspaceMode && workspacePage && vertical.progress < 1f && !searchVisible
    val currentWidgetVisibilityCallback by rememberUpdatedState(onWidgetSurfaceVisible)
    SideEffect { onWidgetSurfaceVisible(widgetSurfaceVisible || popupWidgetVisible) }
    val visibleGlancePage = pageName.takeIf {
        widgetSurfaceVisible && (it == "home" || it.startsWith("widget:"))
    }
    val currentGlanceCallback by rememberUpdatedState(onVisibleGlancePage)
    SideEffect { currentGlanceCallback(visibleGlancePage) }
    DisposableEffect(Unit) {
        onDispose { currentWidgetVisibilityCallback(false); currentGlanceCallback(null) }
    }
    val workspaceGesturesEnabled = workspaceMode && workspacePage && !searchVisible && searchQuery.isBlank() &&
        sorterController == null && !editingSearch && !editingWidgetGrid && !moduleInteractionActive
    fun settle(open: Boolean, immediate: Boolean = false) {
        transitionJob?.cancel()
        savedAppsOpen = open
        transitionJob = scope.launch {
            if (immediate) vertical.snap(open)
            else animate(vertical.progress, if (open) 1f else 0f, animationSpec = tween(260)) { value, _ ->
                vertical.updateProgress(value)
            }
        }
    }
    val connection = remember(vertical, workspaceMode, workspacePage, workspaceGesturesEnabled,
        viewportHeight, pointerActive, activeWorkspaceList, activeDrawerList) {
        object : NestedScrollConnection {
            fun consumeTransition(deltaY: Float): Float {
                val before = vertical.progress
                if (before == 0f && deltaY < 0f) {
                    // A new Home swipe opens the central drawer at its first section,
                    // regardless of the previous category, letter jump, or scroll.
                    requestedDrawerPage = HomePageId.Home
                    drawerRequestSerial += 1
                    railJumpPage = HomePageId.Home
                    railJump = null
                    selectedRailSection = null
                    railJumpSerial += 1
                    listState.requestScrollToItem(0)
                    activeDrawerList = listState
                }
                val translated = vertical.drag(deltaY, viewportHeight.toFloat())
                if (before > 0f && vertical.progress == 0f && deltaY > 0f) routeDragToHome = true
                if (before < 1f && vertical.progress == 1f && deltaY < 0f) routeDragToApps = true
                // The original child keeps this pointer stream. Forward movement
                // beyond the endpoint to the surface that just entered view.
                val remaining = deltaY - translated
                if (deltaY > 0f && translated > 0f && vertical.progress == 0f && remaining > 0f) {
                    val homeScroll = activeWorkspaceList?.dispatchRawDelta(-remaining) ?: 0f
                    return translated - homeScroll
                }
                if (deltaY < 0f && translated < 0f && vertical.progress == 1f && remaining < 0f) {
                    // Finish the opening gesture at the top, without carrying
                    // its remaining travel into Most Used. A fresh swipe scrolls.
                    return deltaY
                }
                return translated
            }
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || !workspaceGesturesEnabled || !pointerActive) return Offset.Zero
                if (routeDragToHome && vertical.progress == 0f) {
                    val homeTaken = -(activeWorkspaceList?.dispatchRawDelta(-available.y) ?: 0f)
                    val remaining = available.y - homeTaken
                    if (remaining < 0f) {
                        routeDragToHome = false
                        return Offset(0f, homeTaken + consumeTransition(remaining))
                    }
                    return Offset(0f, homeTaken)
                }
                if (routeDragToApps && vertical.progress == 1f) {
                    if (available.y > 0f) {
                        routeDragToApps = false
                        return Offset(0f, consumeTransition(available.y))
                    }
                    return Offset(0f, available.y)
                }
                if (vertical.progress <= 0f || vertical.progress >= 1f) return Offset.Zero
                return Offset(0f, consumeTransition(available.y))
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || !workspaceGesturesEnabled || !pointerActive) return Offset.Zero
                if ((vertical.progress == 0f && available.y >= 0f) ||
                    (vertical.progress == 1f && available.y <= 0f)) return Offset.Zero
                return Offset(0f, consumeTransition(available.y))
            }
            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                if (vertical.progress > 0f && vertical.progress < 1f) {
                    settle(vertical.releaseTarget(available.y))
                    return available
                }
                return androidx.compose.ui.unit.Velocity.Zero
            }
        }
    }
    var error by remember { mutableStateOf<String?>(null) }
    val scrollingPages = remember { mutableStateMapOf<HomePageId, Boolean>() }
    val scrollingDrawerPages = remember { mutableStateMapOf<HomePageId, Boolean>() }
    var pagerScrolling by remember { mutableStateOf(false) }
    var drawerPagerScrolling by remember { mutableStateOf(false) }
    val pageScrolling = pagerScrolling || drawerPagerScrolling || scrollingPages.values.any { it } ||
        scrollingDrawerPages.values.any { it }
    val folderBounds = remember { mutableStateMapOf<String, androidx.compose.ui.unit.IntRect>() }
    LaunchedEffect(statuses, folderPressed, openFolderId, pageScrolling) {
        if (!folderPressed && openFolderId == null && !pageScrolling)
            retainedVisibility = statuses.mapValues { it.value.eligible }
    }
    LaunchedEffect(listeningApps, pointerActive, pageScrolling, folderPressed, openFolderId) {
        if (!pointerActive && !pageScrolling && !folderPressed && openFolderId == null)
            retainedListeningApps = listeningApps
    }
    val projection = remember(catalog, snapshot, retainedVisibility) {
        OrganizationProjector.project(catalog, AppCustomizations(), snapshot, retainedVisibility)
    }
    val context = LocalContext.current
    val eligibleApps = remember(projection, catalog.profiles, hiddenKeys) {
        val quiet = catalog.profiles.filter { it.quietModeEnabled }.mapTo(HashSet()) { it.serialNumber }
        projection.globalSearchApps.filter { it.enabled && it.key !in hiddenKeys && it.key.profileSerial !in quiet }
    }
    val eligibleByKey = remember(eligibleApps) { eligibleApps.associateBy { it.key } }
    val visibleFolderIds = remember(projection) {
        (projection.appListFolders + projection.mostUsedFolders).mapTo(HashSet()) { it.definition.id }
    }
    var searchAppAction by remember { mutableStateOf<LaunchableApp?>(null) }
    val previewPackages = buildList {
        if (vertical.progress == 1f && drawerPageName == "home" && !searchVisible && sorterController == null) {
            featuredApps?.let(projection::filterDirectStarred).orEmpty().forEach { app ->
                if (app.enabled && app.key.profileSerial == notificationProfile && app.key in eligibleByKey)
                    add(app.key.packageName)
            }
        }
        showAppPopup?.key?.takeIf { it.profileSerial == notificationProfile && it in eligibleByKey }
            ?.let { add(it.packageName) }
    }.distinct().take(NotificationPreviewContract.MAX_PACKAGES)
    var notificationPreviews by remember(notificationRoute, previewPackages) {
        mutableStateOf(emptyMap<String, NotificationPreviewContract.Summary>())
    }
    val notificationLifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(notificationClient, notificationRoute, previewPackages, notificationLifecycle) {
        if (notificationClient != null && notificationRoute != null && previewPackages.isNotEmpty()) {
            notificationLifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    notificationClient.summaries(notificationRoute, previewPackages).collect { list ->
                        notificationPreviews = list.associateBy { it.packageName }
                    }
                } finally {
                    notificationPreviews = emptyMap()
                }
            }
        }
    }
    fun openNotification(summary: NotificationPreviewContract.Summary) {
        if (notificationClient != null && notificationRoute != null) scope.launch {
            if (notificationClient.open(notificationRoute, summary)) showAppPopup = null
            else Toast.makeText(context, "Notification is unavailable", Toast.LENGTH_SHORT).show()
        }
    }
    var editPopup by remember { mutableStateOf<PopupOwner?>(null) }
    var editingWidgetSlotId by remember { mutableStateOf<String?>(null) }
    val widgetsByPlacement = remember(snapshot.widgets) { snapshot.widgets.associateBy { it.placementId } }
    val widgetAnchors = remember(snapshot.widgets, snapshot.widgetSlots) { snapshot.visibleWidgets }
    fun editWidgetStack(widget: WorkspaceWidget) {
        val slot = snapshot.slotFor(widget)
        if (slot.members.size == 1 && slot.popup == null) onAddStackMember(widget)
        else editingWidgetSlotId = slot.id
    }
    val renderPopupWidget: @Composable (PopupOwner) -> Unit = { owner ->
        snapshot.widgetSlots.firstOrNull { it.popup == owner }?.let { slot ->
            widgetsByPlacement[slot.anchorId]?.let { anchor ->
                WidgetSlotSurface(slot, anchor.copy(heightDp = anchor.heightDp.coerceAtMost(320)),
                    widgetsByPlacement, onSelectWidgetSlotMember,
                    onLongPress = { editingWidgetSlotId = slot.id },
                    widgetContent = widgetContent)
            }
        }
    }
    var shortcutApp by remember { mutableStateOf<LaunchableApp?>(null) }
    fun openPopup(owner: PopupOwner) {
        when (owner) {
            is PopupOwner.App -> if (owner.key in eligibleByKey) showAppPopup = owner
            is PopupOwner.Folder -> if (owner.id in visibleFolderIds) openFolderId = owner.id
        }
    }
    fun selectPopupItem(item: PopupItem) {
        when (item) {
            is PopupItem.App -> eligibleByKey[item.key]?.let(onLaunch)
            is PopupItem.Shortcut -> if (item.value.app in eligibleByKey && shortcuts != null) scope.launch {
                if (!shortcuts.launch(item.value)) {
                    Toast.makeText(context, "Shortcut is unavailable.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    fun openQuickAction() {
        when (val action = snapshot.quickAction) {
            null -> Unit
            is QuickAction.Item -> selectPopupItem(action.item)
            is QuickAction.Popup -> openPopup(action.owner)
            is QuickAction.Module -> if (HomePageId.Module(action.placementId) in snapshot.workspaceSurfacePages()) {
                requestedPage = HomePageId.Module(action.placementId)
                pageRequestSerial++
            }
        }
    }
    val openCurrentPopup by rememberUpdatedState(::openPopup)
    val popupAccess = remember(shortcuts, shortcutHost, trailingPopupAccess, snapshot.popups, snapshot.widgetSlots, sorterController,
        notificationPreviews, notificationProfile) {
        shortcuts?.takeIf { sorterController == null }?.let {
            val owners = snapshot.popups.mapTo(HashSet()) { popup -> popup.owner }
            owners.addAll(snapshot.widgetSlots.mapNotNull { slot -> slot.popup })
            PopupAccess(it, shortcutHost, trailingPopupAccess, { key -> PopupOwner.App(key) in owners ||
                (key.profileSerial == notificationProfile && key.packageName in notificationPreviews) },
                { owner -> openCurrentPopup(owner) }, { owner -> editPopup = owner }, { app -> shortcutApp = app })
        }
    }
    val sorter = sorterController?.state?.collectAsState()?.value
    LaunchedEffect(catalog, hiddenKeys, sorterController) {
        val unavailable = catalog.apps.filter { app -> !app.enabled || catalog.profiles.any {
            it.serialNumber == app.key.profileSerial && it.quietModeEnabled
        } }.mapTo(HashSet()) { it.key }
        sorterController?.updateCatalog(projection.globalSearchApps, hiddenKeys, unavailable)
    }
    LaunchedEffect(sorter?.active) { if (sorter != null && !sorter.active) onExitSorter() }
    LaunchedEffect(homeResetToken) {
        openFolderId = null; editingFolderId = null; organizeApp = null; folderAction = null
        showAppPopup = null; editPopup = null; shortcutApp = null; providerScope = null; searchAppAction = null
        if (workspaceMode && homeResetToken != observedWorkspaceResetToken) {
            editingWidgetGrid = false
            railJump = null
            selectedRailSection = null
            railJumpPage = HomePageId.Home
            requestedPage = HomePageId.Home
            pageRequestSerial += 1
            requestedDrawerPage = HomePageId.Home
            drawerRequestSerial += 1
            homeWorkspaceList.requestScrollToItem(0)
            listState.requestScrollToItem(0)
            settle(false, immediate = true)
        }
        observedWorkspaceResetToken = homeResetToken
    }
    BackHandler(enabled = searchVisible || searchQuery.isNotBlank() || sorterController != null ||
        (workspaceMode && vertical.progress > 0f)) {
        when {
            searchVisible || searchQuery.isNotBlank() -> { providerScope = null; onSearchQueryChange("") }
            sorterController != null -> onExitSorter()
            else -> settle(false)
        }
    }
    val initialPage = when {
        pageName == "home" -> HomePageId.Home
        pageName.startsWith("widget:") -> HomePageId.Widget(pageName.removePrefix("widget:"))
        pageName.startsWith("module:") -> HomePageId.Module(pageName.removePrefix("module:"))
        pageName.startsWith("category:") -> HomePageId.Category(pageName.removePrefix("category:"))
        else -> HomePageId.Category(pageName)
    }
    val pagerGesturesEnabled = !editingSearch && !searchVisible && searchQuery.isBlank() && sorter == null &&
        openFolderId == null && organizeApp == null && folderAction == null &&
        categoryMembers == null && editingFolderId == null && !setupSorter && !editingWidgetGrid &&
        vertical.progress == 0f
    val pageKind = when {
        pageName == "home" -> "home"
        pageName.startsWith("module:") -> "module"
        pageName.startsWith("widget:") -> "widget"
        else -> "category"
    }
    LaunchedEffect(pageKind, pagerGesturesEnabled, editingSearch, searchQuery.isBlank(), sorter == null,
        openFolderId == null, organizeApp == null, folderAction == null,
        categoryMembers == null, editingFolderId == null, setupSorter, editingWidgetGrid,
        moduleInteractionActive, vertical.progress == 0f, pagerScrolling, drawerPagerScrolling,
        pageScrolling, pointerActive) {
        Log.d("WorkspaceGestureGate", "page=$pageKind enabled=$pagerGesturesEnabled " +
            "editingSearch=$editingSearch queryEmpty=${searchQuery.isBlank()} sorterAbsent=${sorter == null} " +
            "folderAbsent=${openFolderId == null} organizeAbsent=${organizeApp == null} " +
            "folderActionAbsent=${folderAction == null} categoryMembersAbsent=${categoryMembers == null} " +
            "editingFolderAbsent=${editingFolderId == null} setupSorter=$setupSorter " +
            "editingWidgetGrid=$editingWidgetGrid moduleInteraction=$moduleInteractionActive " +
            "verticalProgress=${vertical.progress} pagerScrolling=$pagerScrolling " +
            "drawerPagerScrolling=$drawerPagerScrolling pageScrolling=$pageScrolling pointerActive=$pointerActive")
    }
    val hiddenSearchSemantics = if (searchVisible) Modifier.clearAndSetSemantics {} else Modifier
    CompositionLocalProvider(LocalPopupAccess provides popupAccess) {
    Box(Modifier.fillMaxSize().focusRequester(neutralFocusRequester)
        .focusable(enabled = pageName == "home").clipToBounds()
        .background(if (wallpaperMode) Color.Transparent else MaterialTheme.colorScheme.background)
        .onSizeChanged { viewportHeight = it.height }
        .onGloballyPositioned { if (horizontalHinge != null) workspaceTopPx = it.positionInWindow().y.roundToInt() }
        .then(if (workspaceMode) Modifier.nestedScroll(connection).pointerInput(workspaceGesturesEnabled) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                transitionJob?.cancel()
                pointerActive = true
                routeDragToHome = false
                routeDragToApps = false
                try {
                    var pressed: Boolean
                    do {
                        pressed = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
                    } while (pressed)
                } finally {
                    pointerActive = false
                    routeDragToHome = false
                    routeDragToApps = false
                    when {
                        vertical.progress == 0f -> savedAppsOpen = false
                        vertical.progress == 1f -> savedAppsOpen = true
                        else -> settle(vertical.releaseTarget())
                    }
                }
            }
        } else Modifier)) {
        if (workspaceMode && wallpaperMode) WallpaperHomeScrim(wallpaperDimmingPercent, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().clipToBounds()) {
        LauncherPages(snapshot = if (sorter != null) snapshot.copy(categoriesEnabled = false) else snapshot,
            pageSequence = if (workspaceMode) snapshot.workspaceSurfacePages() else
                (if (sorter != null) snapshot.copy(categoriesEnabled = false) else snapshot).visiblePageOrder(),
            gesturesEnabled = pagerGesturesEnabled,
            homeResetToken = homeResetToken, initialPageId = initialPage,
            requestedPage = requestedPage, pageRequestSerial = pageRequestSerial,
            modifier = Modifier.offset { IntOffset(0, if (workspaceMode && workspacePage) (-vertical.progress * viewportHeight).roundToInt() else 0) }
                .then(hiddenSearchSemantics),
            onScrollingChange = { pagerScrolling = it },
            onPageChanged = {
                val nextPageName = when (it) {
                HomePageId.Home -> "home"
                is HomePageId.Category -> "category:${it.id}"
                is HomePageId.Widget -> "widget:${it.id}"
                is HomePageId.Module -> "module:${it.placementId}"
                }
                if (pageName != nextPageName) {
                    if (pageName.startsWith("module:") && nextPageName == "home") homeFocusRequest++
                    moduleInteractionActive = false
                }
                pageName = nextPageName
            },
            renderPage = { page ->
                val category = (page as? HomePageId.Category)?.let { id -> snapshot.categories.firstOrNull { it.id == id.id } }
                val widgetPage = (page as? HomePageId.Widget)?.let { id -> snapshot.workspacePages.firstOrNull { it.id == id.id } }
                val apps = when {
                    sorter != null -> sorter.rows.map { it.app.copy(enabled = it.available && it.app.enabled) }
                    category != null -> projection.categoryPages[category.id].orEmpty()
                    else -> projection.homeApps
                }
                val pageList = when {
                    page == HomePageId.Home && !workspaceMode -> listState
                    page == HomePageId.Home -> homeWorkspaceList
                    else -> rememberLazyListState()
                }
                LaunchedEffect(page, pageList.isScrollInProgress) {
                    scrollingPages[page] = pageList.isScrollInProgress
                }
                DisposableEffect(page) { onDispose { scrollingPages.remove(page) } }
                val featured = if (category == null && sorter == null) featuredApps?.let(projection::filterDirectStarred) else null
                if (workspaceMode && page is HomePageId.Module && sorter == null) {
                    if (pageName == "module:${page.placementId}") SideEffect { activeWorkspaceList = null }
                    Box(Modifier.fillMaxSize().padding(bottom = 72.dp)) {
                        modulePageContent(page.placementId, pageName == "module:${page.placementId}" && vertical.progress == 0f && !searchVisible,
                            { interacting ->
                                if (pageName == "module:${page.placementId}") {
                                    moduleInteractionActive = interacting && vertical.progress == 0f
                                }
                            },
                            { destination ->
                                if (pageName == "module:${page.placementId}") when (destination) {
                                    "home" -> {
                                        settle(false)
                                        requestedPage = HomePageId.Home
                                        pageRequestSerial += 1
                                    }
                                    "apps" -> {
                                        requestedDrawerPage = HomePageId.Home
                                        drawerRequestSerial += 1
                                        settle(true)
                                    }
                                    "previous", "next" -> {
                                        val sequence = snapshot.workspaceSurfacePages()
                                        val index = sequence.indexOf(page)
                                        val target = index + if (destination == "previous") -1 else 1
                                        if (target in sequence.indices) {
                                            requestedPage = sequence[target]
                                            pageRequestSerial += 1
                                        }
                                    }
                                    "settings" -> onOpenSettings()
                                }
                            })
                    }
                } else if (workspaceMode && (page == HomePageId.Home || page is HomePageId.Widget) && sorter == null) {
                    val pageKey = if (page == HomePageId.Home) "home" else "widget:${(page as HomePageId.Widget).id}"
                    if (pageName == pageKey) SideEffect { activeWorkspaceList = pageList }
                    WorkspaceHome(
                        pageId = pageKey,
                        pageTitle = widgetPage?.name,
                        glanceContent = { glanceContent(pageKey, visibleGlancePage == pageKey) },
                        preferences = snapshot.workspacePreferences,
                        widgets = widgetAnchors,
                        widgetSlots = snapshot.widgetSlots,
                        onEditWidgetStack = ::editWidgetStack,
                        canFitHalfWidget = canFitHalfWidget,
                        widgetContent = { widget, onLongPress ->
                            var slotHeightDp by rememberSaveable(widget.appWidgetId, widget.heightDp, widget.paddingDp) {
                                mutableIntStateOf(widget.heightDp + widget.paddingDp * 2)
                            }
                            if (widgetSurfaceVisible && pageName == pageKey) {
                                Box(Modifier.fillMaxWidth().onSizeChanged { size ->
                                    if (size.height > 0) slotHeightDp = with(density) { size.height.toDp().value.roundToInt() }
                                }) {
                                    WidgetSlotSurface(snapshot.slotFor(widget), widget, widgetsByPlacement,
                                        onSelectWidgetSlotMember, onLongPress, widgetContent)
                                }
                            } else {
                                Spacer(Modifier.fillMaxWidth().height(slotHeightDp.dp))
                            }
                        },
                        listeningApps = if (page == HomePageId.Home) retainedListeningApps else emptyList(),
                        pinnedKeys = pinnedAppKeys,
                        listState = pageList,
                        wallpaperMode = wallpaperMode,
                        showIcons = showAppIcons,
                        onLaunch = onLaunch,
                        onPinApp = onPinApp, onAppInfo = onAppInfo, onUninstallApp = onUninstallApp,
                        onRenameApp = onRenameApp, onHideApp = onHideApp,
                        onOrganizeApp = { organizeApp = it },
                        onAddWidget = { onAddWidget(pageKey) },
                        onEditWorkspace = { onEditWorkspace(pageKey) },
                        onOpenWorkspaceAdvanced = { onOpenWorkspaceAdvanced(pageKey) },
                        onQuickAction = if (page == HomePageId.Home && snapshot.quickAction != null)
                            ::openQuickAction else null,
                        widgetLayoutLimits = widgetLayoutLimits,
                        onSaveWidgetGrid = onSaveWidgetGrid,
                        onRemoveWidget = onRemoveWidget,
                        onEditingChange = { editingWidgetGrid = it },
                        pageActive = pageName == pageKey,
                        clockActive = pageName == pageKey && vertical.progress < 1f,
                        modifier = Modifier.fillMaxSize().padding(top = paneInsets.top, bottom = paneInsets.bottom),
                        alphabetSide = drawerPreferences.alphabetSide,
                    )
                } else HomeScreen(
                    catalog = catalog.copy(apps = apps),
                    searchApps = if (sorter != null) apps else projection.globalSearchApps,
                    orderedApps = when {
                        sorter != null -> apps
                        category != null -> null
                        else -> orderedApps?.filter { it.key in projection.homeKeys }
                    },
                    pageTitle = category?.name,
                    listTopInset = if (sorter != null) with(density) { sorterHeaderHeight.toDp() } else 0.dp,
                    listState = pageList,
                    onLaunch = onLaunch, onRefresh = onRefresh, onMakeDefault = onMakeDefault,
                    onOpenSettings = { if (sorterController != null) onExitSorter(); onOpenSettings() },
                    showMakeDefault = showMakeDefault && category == null,
                    searchQuery = if (workspaceMode && sorter == null) "" else searchQuery,
                    onSearchQueryChange = onSearchQueryChange,
                    showAppIcons = showAppIcons, wallpaperMode = wallpaperMode,
                    wallpaperDimmingPercent = wallpaperDimmingPercent,
                    featuredApps = featured,
                    pinnedAppKeys = pinnedAppKeys, featuredMessage = featuredMessage,
                    onOpenFeaturedSettings = onOpenFeaturedSettings,
                    featuredNeedsPermission = featuredNeedsPermission,
                    onOpenFeaturedManagement = onOpenFeaturedManagement,
                    onPinApp = onPinApp, onAppInfo = onAppInfo,
                    onUninstallApp = onUninstallApp, onRenameApp = onRenameApp, onHideApp = onHideApp,
                    onOrganizeApp = { organizeApp = it },
                    alphabeticalSections = if (category != null || sorter != null) true else alphabeticalSections,
                    homeResetToken = homeResetToken,
                    folders = if (category == null && sorter == null) projection.appListFolders.map { it.definition } else emptyList(),
                    featuredFolders = if (category == null && sorter == null)
                        projection.mostUsedFolders.map { it.definition } else emptyList(),
                    featuredPinOrder = if (category == null && sorter == null)
                        drawerPinOrder(projection.visiblePinRefs, mostUsedEnabled) else emptyList(),
                    onOpenFolder = { openFolderId = it.id }, onEditFolder = { editingFolderId = it.id },
                    onFolderPress = { folderPressed = it }, onEditingChange = { editingSearch = it },
                    onFolderBounds = { id, bounds -> folderBounds[id] = bounds },
                    onAddCategoryApps = if (category != null) ({ categoryMembers = category.id }) else null,
                    onStartCategorySorter = if (category != null) ({ setupSorter = true }) else null,
                    appRowContent = if (sorter != null && sorterController != null) { app, rowContent ->
                        sorter.rows.firstOrNull { it.app.key == app.key }?.let { row ->
                            MegaSorterRow(row, sorter, onAssign = { sorterController.assign(app.key, it) }, content = rowContent)
                        }
                    } else null,
                    drawWallpaperScrim = !workspaceMode,
                    alphabetSide = drawerPreferences.alphabetSide,
                )
            })
        }
        if (workspaceMode && workspacePage && sorter == null) {
            Box(Modifier.fillMaxSize().clipToBounds()
                .offset { IntOffset(0, ((1f - vertical.progress) * viewportHeight).roundToInt()) }
                .testTag("workspace-all-apps").then(hiddenSearchSemantics)
                .padding(top = paneInsets.top, bottom = paneInsets.bottom)) {
                LauncherPages(
                    snapshot = snapshot,
                    pageSequence = snapshot.drawerSurfacePages(),
                    testTag = "drawer-pages",
                    handleBack = false,
                    gesturesEnabled = vertical.progress == 1f && searchQuery.isBlank() &&
                        !editingSearch && !editingWidgetGrid && openFolderId == null &&
                        organizeApp == null && folderAction == null && categoryMembers == null &&
                        editingFolderId == null && !setupSorter,
                    homeResetToken = homeResetToken,
                    initialPageId = if (drawerPageName.startsWith("category:"))
                        HomePageId.Category(drawerPageName.removePrefix("category:")) else HomePageId.Home,
                    requestedPage = requestedDrawerPage,
                    pageRequestSerial = drawerRequestSerial,
                    onScrollingChange = { drawerPagerScrolling = it },
                    onPageChanged = { drawerPageName = when (it) {
                        HomePageId.Home -> "home"
                        is HomePageId.Category -> "category:${it.id}"
                        is HomePageId.Widget -> "home"
                        is HomePageId.Module -> "home"
                    } },
                    renderPage = { page ->
                        val category = (page as? HomePageId.Category)?.let { id ->
                            snapshot.categories.firstOrNull { it.id == id.id }
                        }
                        val pageKey = if (category == null) "home" else "category:${category.id}"
                        val pageList = if (category == null) listState else rememberLazyListState()
                        if (drawerPageName == pageKey) SideEffect { activeDrawerList = pageList }
                        LaunchedEffect(page, pageList.isScrollInProgress) {
                            scrollingDrawerPages[page] = pageList.isScrollInProgress
                        }
                        DisposableEffect(page) { onDispose { scrollingDrawerPages.remove(page) } }
                        HomeScreen(
                            catalog = catalog.copy(apps = if (category == null) projection.homeApps
                                else projection.categoryPages[category.id].orEmpty()),
                            searchApps = projection.globalSearchApps,
                            orderedApps = if (category == null)
                                orderedApps?.filter { it.key in projection.homeKeys } else null,
                            pageTitle = category?.name,
                            listState = pageList,
                            onLaunch = onLaunch, onRefresh = onRefresh, onMakeDefault = onMakeDefault,
                            onOpenSettings = onOpenSettings,
                            showMakeDefault = showMakeDefault && category == null,
                            searchQuery = "", onSearchQueryChange = onSearchQueryChange,
                            showAppIcons = showAppIcons, wallpaperMode = wallpaperMode,
                            wallpaperDimmingPercent = wallpaperDimmingPercent,
                            featuredApps = if (category == null)
                                featuredApps?.let(projection::filterDirectStarred) else null,
                            notificationPreview = { app ->
                                if (app.key.profileSerial == notificationProfile) {
                                    notificationPreviews[app.key.packageName]?.let { summary ->
                                        NotificationPreviewRow(summary, wallpaperMode, ::openNotification)
                                    }
                                }
                            },
                            pinnedAppKeys = pinnedAppKeys, featuredMessage = featuredMessage,
                            featuredNeedsPermission = featuredNeedsPermission,
                            onOpenFeaturedSettings = onOpenFeaturedSettings,
                            onOpenFeaturedManagement = onOpenFeaturedManagement,
                            onPinApp = onPinApp, onAppInfo = onAppInfo, onUninstallApp = onUninstallApp,
                            onRenameApp = onRenameApp, onHideApp = onHideApp,
                            onOrganizeApp = { organizeApp = it },
                            alphabeticalSections = true,
                            homeResetToken = homeResetToken,
                            folders = if (category == null) projection.appListFolders.map { it.definition }
                                else emptyList(),
                            featuredFolders = if (category == null) projection.mostUsedFolders.map { it.definition }
                                else emptyList(),
                            featuredPinOrder = if (category == null)
                                drawerPinOrder(projection.visiblePinRefs, mostUsedEnabled) else emptyList(),
                            onOpenFolder = { openFolderId = it.id },
                            onEditFolder = { editingFolderId = it.id },
                            onFolderPress = { folderPressed = it },
                            onFolderBounds = { id, bounds -> folderBounds[id] = bounds },
                            onAddCategoryApps = if (category != null) ({ categoryMembers = category.id }) else null,
                            onStartCategorySorter = if (category != null) ({ setupSorter = true }) else null,
                            showChrome = false, showAlphabetRail = false, enableReachability = false,
                            externalJump = if (railJumpPage == page) railJump else null,
                            externalJumpSerial = if (railJumpPage == page) railJumpSerial else 0,
                            drawWallpaperScrim = false,
                            alphabetSide = drawerPreferences.alphabetSide,
                            reserveAlphabetGutter = true,
                            twoColumnDrawer = drawerPreferences.twoColumns,
                            drawerHinge = drawerHinge?.takeIf { it.vertical },
                        )
                    },
                )
            }
            val locale = LocalConfiguration.current.locales[0]
            val categoryRailId = drawerPageName.removePrefix("category:")
                .takeIf { drawerPageName.startsWith("category:") && vertical.progress == 1f }
            val categoryRailApps = categoryRailId?.let { projection.categoryPages[it].orEmpty() }
            val railApps = categoryRailApps ?: projection.homeApps
            val sections = remember(railApps, orderedApps, categoryRailId, locale) {
                val order = if (categoryRailId == null)
                    orderedApps?.filter { it.key in projection.homeKeys } else null
                HomeSectionBuilder(locale).sections(homeOrderedApps(railApps, order, locale))
            }
            val hasFeatured = featuredApps != null
            val hasFolders = projection.mostUsedFolders.isNotEmpty() || projection.appListFolders.isNotEmpty()
            val alphabet = remember(sections, hasFolders, hasFeatured, categoryRailId) {
                if (categoryRailId != null) sections.map { it.label } else
                    (if (hasFeatured) listOf("★") else emptyList()) +
                        (if (hasFolders) listOf("◇") else emptyList()) + sections.map { it.label }
            }
            fun jumpToSection(label: String) {
                val target = categoryRailId?.let { HomePageId.Category(it) } ?: HomePageId.Home
                railJumpPage = target
                railJump = if (label == "◇") "Folders" else label
                selectedRailSection = label
                selectedRailPage = if (categoryRailId == null) "home" else "category:$categoryRailId"
                railJumpSerial += 1
                if (target == HomePageId.Home) {
                    requestedDrawerPage = HomePageId.Home
                    drawerRequestSerial += 1
                }
                settle(true)
            }
            val showRail = (vertical.progress == 1f || (pageName == "home" && snapshot.workspacePreferences.showHomeAlphabet)) &&
                !searchVisible && searchQuery.isBlank() && !editingSearch && !editingWidgetGrid &&
                !drawerPagerScrolling && alphabet.isNotEmpty()
            if (showRail) AlphabetRail(
                alphabet = alphabet,
                populated = alphabet.toSet(),
                onSelect = ::jumpToSection,
                wallpaperMode = wallpaperMode,
                side = drawerPreferences.alphabetSide,
                currentSection = selectedRailSection.takeIf { selectedRailPage == drawerPageName },
                modifier = Modifier.align(if (drawerPreferences.alphabetSide == AlphabetSide.LEFT)
                    AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight)
                    .navigationBarsPadding().padding(top = paneInsets.top, bottom = maxOf(72.dp, paneInsets.bottom)),
            )
            val focusRequester = remember { FocusRequester() }
            val keyboardHandler by rememberUpdatedState<(KeyEvent) -> Boolean>({ event ->
                if (editingWidgetGrid || moduleInteractionActive || showAppPopup != null || editPopup != null || shortcutApp != null ||
                    searchAppAction != null || openFolderId != null || organizeApp != null ||
                    folderAction != null || categoryMembers != null || editingFolderId != null || setupSorter) {
                    false
                } else when (val action = drawerKeyboardAction(event)) {
                    DrawerKeyboardAction.Search -> {
                        focusRequester.requestFocus()
                        true
                    }
                    is DrawerKeyboardAction.Jump -> {
                        if (!showRail) false else {
                            val section = alphabet.firstOrNull { it.equals(action.section, ignoreCase = true) }
                            if (section == null) false else {
                                jumpToSection(section)
                                true
                            }
                        }
                    }
                    null -> false
                }
            })
            val registerKeyboardHandler by rememberUpdatedState(onKeyboardHandler)
            DisposableEffect(Unit) {
                registerKeyboardHandler { keyboardHandler(it) }
                onDispose { registerKeyboardHandler(null) }
            }
            val focusManager = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
            val searchIndex = remember(projection, eligibleApps) {
                val folders = (projection.appListFolders + projection.mostUsedFolders).map { it.definition }
                LauncherSearchIndex(eligibleApps, folders)
            }
            val scoped = providerScope
            val contactQuery = searchQuery.trim().takeIf {
                contactsSearch != null && searchVisible && scoped == null && it.isNotEmpty() && !it.startsWith('=')
            }
            var contactMatches by remember(contactsSearch, contactQuery) {
                mutableStateOf(emptyList<ContactSearchMatch>())
            }
            LaunchedEffect(contactsSearch, contactQuery) {
                if (contactsSearch != null && contactQuery != null) {
                    delay(160)
                    contactMatches = contactsSearch.find(contactQuery)
                }
            }
            LaunchedEffect(scoped, searchSources) {
                if (scoped == null) return@LaunchedEffect
                if (scoped.source !in searchSources) {
                    providerScope = null
                    onSearchQueryChange("")
                    return@LaunchedEffect
                }
                delay((scoped.expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                providerScope = null
                onSearchQueryChange("")
            }
            var submission by remember(scoped, searchQuery) { mutableIntStateOf(0) }
            var scopedResults by remember(scoped, searchQuery) { mutableStateOf<List<ProviderSearchAction>?>(null) }
            var providerBusy by remember(scoped, searchQuery) { mutableStateOf(false) }
            var providerFailed by remember(scoped, searchQuery) { mutableStateOf(false) }
            LaunchedEffect(scoped, searchQuery, submission, searchSources) {
                if (scoped == null || scoped.source !in searchSources || submission == 0) return@LaunchedEffect
                providerBusy = true
                providerFailed = false
                scopedResults = searchProvider?.query(scoped, searchQuery.trim())
                providerFailed = scopedResults == null
                providerBusy = false
            }
            val results = remember(searchIndex, searchQuery, searchScores, contactMatches, onWebSearch != null, scoped,
                scopedResults, searchActions, searchVisible, searchSources) {
                when {
                    !searchVisible -> emptyList()
                    scoped != null -> scopedResults.orEmpty().filter { it.source in searchSources }
                        .map(LauncherSearchResult::Provider)
                    else -> {
                        val needle = searchText(searchQuery)
                        val local = searchIndex.find(searchQuery, searchScores, web = false, contacts = contactMatches)
                        val commands = searchActions.filter {
                            it.source in searchSources && it.expiresAt > SystemClock.elapsedRealtime() &&
                                (needle in searchText(it.row.title) || needle in searchText(it.row.keywords))
                        }.map(LauncherSearchResult::Provider)
                        local + commands + listOfNotNull(LauncherSearchResult.Web.takeIf { onWebSearch != null })
                    }
                }
            }
            var selectedResult by remember(searchQuery, scoped) { mutableIntStateOf(0) }
            fun dismissSearch() {
                keyboard?.hide()
                focusManager.clearFocus()
                providerScope = null
                onSearchQueryChange("")
            }
            fun submitScope() {
                if (!providerBusy && !searchQuery.isBlank()) {
                    submission++
                    keyboard?.hide()
                }
            }
            fun selectResult(result: LauncherSearchResult) {
                val query = searchQuery
                when (result) {
                    is LauncherSearchResult.Calculation -> {
                        clipboard.setPrimaryClip(ClipData.newPlainText("Result", result.value))
                        return
                    }
                    is LauncherSearchResult.Contact -> {
                        if (contactsSearch?.open(result.match) == true) dismissSearch()
                        else Toast.makeText(context, "Could not open this contact.", Toast.LENGTH_SHORT).show()
                        return
                    }
                    is LauncherSearchResult.Provider -> {
                        if (result.action.row.scope) {
                            if (result.action.source !in searchSources ||
                                result.action.expiresAt <= SystemClock.elapsedRealtime()) return
                            providerScope = result.action
                            onScopedSearchChanged(true)
                            onSearchQueryChange("")
                            focusRequester.requestFocus()
                            keyboard?.show()
                        } else scope.launch {
                            if (searchProvider?.open(result.action) == true) dismissSearch()
                            else Toast.makeText(context, "Add-on action expired or is unavailable.", Toast.LENGTH_SHORT).show()
                        }
                        return
                    }
                    else -> Unit
                }
                dismissSearch()
                when (result) {
                    is LauncherSearchResult.App -> onLaunch(result.app)
                    is LauncherSearchResult.Folder -> openFolderId = result.folder.id
                    is LauncherSearchResult.Destination -> onOpenSettingsPage(result.page)
                    LauncherSearchResult.Web -> onWebSearch?.invoke(query.trim())
                    else -> Unit
                }
            }
            BackHandler(enabled = editingSearch) {
                keyboard?.hide()
                focusManager.clearFocus()
            }
            if (searchVisible) Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .statusBarsPadding().navigationBarsPadding().imePadding()
                .padding(top = paneInsets.top, bottom = maxOf(64.dp, paneInsets.bottom))
                .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }) {
                if (scoped != null) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(scoped.row.title, Modifier.weight(1f).padding(start = 12.dp), maxLines = 1)
                        TextButton(onClick = ::submitScope, enabled = searchQuery.isNotBlank() && !providerBusy) { Text("Search") }
                        TextButton(onClick = ::dismissSearch) { Text("Close") }
                    }
                }
                LauncherSearchResults(results, selectedResult, ::selectResult, Modifier.weight(1f).fillMaxWidth(),
                    showAppIcons = showAppIcons, emptyLabel = when {
                        scoped == null -> "No results"
                        providerBusy -> "Searching…"
                        providerFailed -> "Could not search this add-on. Try again."
                        scopedResults == null -> "Enter a query and tap Search."
                        else -> "No results"
                    }, onAppActions = { app ->
                        keyboard?.hide()
                        focusManager.clearFocus()
                        searchAppAction = app
                    })
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding()
                .background(if (wallpaperMode) Color.Black.copy(alpha = 0.65f) else MaterialTheme.colorScheme.background),
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = {
                        if (vertical.progress < 1f) {
                            requestedDrawerPage = HomePageId.Home
                            drawerRequestSerial++
                            railJumpPage = HomePageId.Home
                            railJump = null
                            selectedRailSection = null
                            railJumpSerial++
                            listState.requestScrollToItem(0)
                            activeDrawerList = listState
                            settle(true)
                        } else settle(false)
                    },
                    enabled = !editingWidgetGrid && !searchVisible,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.width(72.dp).testTag(if (vertical.progress < 1f) "workspace-apps-action" else "workspace-home-action"),
                ) { Text(if (vertical.progress < 1f) "Apps" else "Home", maxLines = 1) }
                if (quickInline && snapshot.quickAction != null && pageName == "home" && vertical.progress == 0f &&
                    !searchVisible && !editingSearch && !editingWidgetGrid) {
                    Box(Modifier.size(48.dp).combinedClickable(
                        onClick = ::openQuickAction,
                        onLongClick = { onOpenSettingsPage(SettingsPage.QUICK_ACTION) },
                        onLongClickLabel = "Edit Quick action",
                    ).semantics { contentDescription = "Quick action" }.testTag("home-quick-action"),
                        contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_app_action_pin), null, Modifier.size(20.dp),
                            tint = if (wallpaperMode) Color.White else MaterialTheme.colorScheme.onSurface)
                    }
                }
                Box(Modifier.weight(1f)) {
                    HomeBottomControls(
                        query = searchQuery,
                        onQueryChange = { onSearchQueryChange(it.take(LauncherSearchContract.MAX_QUERY_LENGTH)) },
                        focusRequester = focusRequester,
                        onEditingChange = { editingSearch = it },
                        onSearchAction = {
                            if (scoped != null && scopedResults == null) submitScope()
                            else results.getOrNull(selectedResult)?.let(::selectResult)
                                ?: run { keyboard?.hide(); focusManager.clearFocus() }
                        },
                        onSearchKey = { key ->
                            if (scoped != null && scopedResults == null && (key == Key.Enter || key == Key.NumPadEnter)) {
                                submitScope()
                                true
                            } else if (results.isEmpty()) false
                            else when (key) {
                                Key.DirectionDown -> { selectedResult = (selectedResult + 1).coerceAtMost(results.lastIndex); true }
                                Key.DirectionUp -> { selectedResult = (selectedResult - 1).coerceAtLeast(0); true }
                                Key.Enter, Key.NumPadEnter -> { results.getOrNull(selectedResult)?.let(::selectResult); true }
                                else -> false
                            }
                        },
                        onOpenSettings = {
                            keyboard?.hide()
                            focusManager.clearFocus()
                            onOpenSettings()
                        },
                        wallpaperMode = wallpaperMode,
                    )
                }
            }
        }
        if (sorter != null && sorterController != null) MegaSorterOverlay(sorter,
            onExit = onExitSorter, onUndo = sorterController::undo,
            onHeaderHeightChanged = { sorterHeaderHeight = it },
            modifier = Modifier.statusBarsPadding().navigationBarsPadding().padding(bottom = 80.dp))
    }
    openFolderId?.let { id -> snapshot.folders.firstOrNull { it.id == id }?.let { folder ->
        FolderPopup(folder, catalog.apps, hiddenKeys,
            catalog.profiles.filter { it.quietModeEnabled }.map { it.serialNumber }.toSet(),
            onDismiss = { openFolderId = null }, onLaunch = { openFolderId = null; onLaunch(it) },
            onOpenActions = { openFolderId = null; folderAction = folder.id to it },
            onAddApps = { openFolderId = null; editingFolderId = folder.id },
            onEditFolder = { openFolderId = null; editingFolderId = folder.id },
            anchorBounds = folderBounds[folder.id],
            onEditPopup = if (shortcuts == null) null else ({ openFolderId = null; editPopup = PopupOwner.Folder(folder.id) }),
            extraActions = {
                if (shortcuts != null) PopupItemRows(
                    snapshot.popups.firstOrNull { it.owner == PopupOwner.Folder(folder.id) }?.items.orEmpty(),
                    eligibleApps, shortcuts,
                ) { item -> openFolderId = null; selectPopupItem(item) }
                renderPopupWidget(PopupOwner.Folder(folder.id))
            })
    } }
    editingFolderId?.let { id -> OrganizationFoldersDialog(snapshot, catalog.apps, runtime,
        mostUsedEnabled, initialFolderId = id, onDismiss = { editingFolderId = null }) }
    organizeApp?.let { app -> AppOrganizationPicker(app, snapshot, mostUsedEnabled,
        categoryMembership = { id, key -> snapshot.categories.firstOrNull { it.id == id }?.let { category ->
            catalog.apps.firstOrNull { it.key == key }?.let { CategoryClassifier.membership(snapshot, category, it) }
        } ?: false }, onUpdate = runtime::update, onDismiss = { organizeApp = null }) }
    folderAction?.let { (folderId, app) -> AppActionsSheet(app, rememberAppIcon(app), app.key in pinnedAppKeys,
        onDismiss = { folderAction = null }, onPinApp = onPinApp, onAppInfo = onAppInfo,
        onUninstallApp = onUninstallApp, onRenameApp = onRenameApp, onHideApp = onHideApp,
        onOrganizeApp = { organizeApp = it }, onRemoveFromFolder = {
            snapshot.folders.firstOrNull { it.id == folderId }?.let { folder -> scope.launch {
                runtime.update(OrganizationBatch(listOf(OrganizationEdit.UpdateFolder(
                    folder.copy(members = folder.members.filterNot { key -> key == app.key }))), snapshot.revision))
                    .onFailure { error = it.message ?: "Could not remove app from folder" }
            } }
        }) }
    searchAppAction?.let { app ->
        AppActionsSheet(app, rememberAppIcon(app), app.key in pinnedAppKeys,
            onDismiss = { searchAppAction = null }, onPinApp = onPinApp, onAppInfo = onAppInfo,
            onUninstallApp = onUninstallApp, onRenameApp = onRenameApp, onHideApp = onHideApp,
            onOrganizeApp = { organizeApp = it })
    }
    if (shortcuts != null) {
        fun title(owner: PopupOwner): String = when (owner) {
            is PopupOwner.App -> eligibleByKey[owner.key]?.label ?: owner.key.packageName
            is PopupOwner.Folder -> snapshot.folders.firstOrNull { it.id == owner.id }?.name ?: "Folder"
        }
        showAppPopup?.let { owner ->
            LauncherActionSheet(title(owner), { showAppPopup = null }) {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    if (owner.key.profileSerial == notificationProfile) {
                        notificationPreviews[owner.key.packageName]?.let { preview ->
                            NotificationPreviewRow(preview, wallpaperMode = false, ::openNotification)
                        }
                    }
                    PopupItemRows(snapshot.popups.firstOrNull { it.owner == owner }?.items.orEmpty(),
                        eligibleApps, shortcuts) { item -> showAppPopup = null; selectPopupItem(item) }
                    renderPopupWidget(owner)
                }
                TextButton(onClick = { showAppPopup = null; editPopup = owner },
                    modifier = Modifier.padding(horizontal = 16.dp)) { Text("Edit pop-up") }
            }
        }
        editPopup?.let { owner ->
            val revision = remember(owner) { snapshot.revision }
            val popupWidget = snapshot.widgetSlots.firstOrNull { it.popup == owner }
            PopupEditor(title(owner), snapshot.popups.firstOrNull { it.owner == owner }?.items.orEmpty(),
                eligibleApps, shortcuts, onSave = { items ->
                    runtime.update(OrganizationBatch(listOf(OrganizationEdit.SetPopup(LauncherPopup(owner, items))),
                        revision)).isSuccess
                }, onDismiss = { editPopup = null }, widgetAction = {
                    editPopup = null
                    if (popupWidget == null) onAddPopupWidget(owner)
                    else editingWidgetSlotId = popupWidget.id
                }, widgetActionLabel = if (popupWidget == null) "Add widget" else "Edit widgets")
        }
        shortcutApp?.let { app ->
            LauncherActionSheet("${app.label} shortcuts", { shortcutApp = null }) {
                PopupShortcutRows(app, shortcuts,
                    onLaunch = { shortcutApp = null; selectPopupItem(PopupItem.Shortcut(it)) },
                    onPin = { shortcut ->
                        val owner = PopupOwner.App(app.key)
                        val item = PopupItem.Shortcut(shortcut)
                        val items = snapshot.popups.firstOrNull { it.owner == owner }?.items.orEmpty()
                        val next = items.filterNot { popupItemIdentity(it) == popupItemIdentity(item) } + item
                        scope.launch {
                            runtime.update(OrganizationBatch(listOf(OrganizationEdit.SetPopup(LauncherPopup(owner, next))),
                                snapshot.revision)).onSuccess { shortcutApp = null; showAppPopup = owner }
                                .onFailure { error = it.message ?: "Could not pin shortcut" }
                        }
                    })
            }
        }
    }
    editingWidgetSlotId?.let { id -> snapshot.widgetSlots.firstOrNull { it.id == id }?.let { slot ->
        WidgetSlotEditor(slot,
            label = { member -> widgetsByPlacement[member]?.let(widgetLabel) ?: "Unavailable widget" },
            onAdd = {
                editingWidgetSlotId = null
                val popup = slot.popup
                if (popup != null) onAddPopupWidget(popup)
                else widgetsByPlacement[slot.anchorId]?.let(onAddStackMember)
            },
            previewUnstack = previewWidgetUnstack, onSave = onSaveWidgetSlot,
            onDismiss = { editingWidgetSlotId = null })
    } }
    if (setupSorter) OrganizationSorterSetup(snapshot, runtime,
        onStart = { left, right -> setupSorter = false; onStartSorter(left, right) },
        onDismiss = { setupSorter = false })
    categoryMembers?.let { id -> CategoryMembersDialog(id, snapshot, catalog.apps, runtime::update,
        onDismiss = { categoryMembers = null }) }
    error?.let { message -> AlertDialog(onDismissRequest = { error = null }, text = { Text(message) },
        confirmButton = { TextButton(onClick = { error = null }) { Text("Close") } }) }
    }
}
