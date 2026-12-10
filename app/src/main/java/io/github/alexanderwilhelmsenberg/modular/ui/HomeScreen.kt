package io.github.alexanderwilhelmsenberg.modular.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import io.github.alexanderwilhelmsenberg.modular.apps.AppCatalog
import io.github.alexanderwilhelmsenberg.modular.apps.AppKey
import io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp
import io.github.alexanderwilhelmsenberg.modular.apps.rememberAppIcon
import io.github.alexanderwilhelmsenberg.modular.appearance.WallpaperHomeScrim
import io.github.alexanderwilhelmsenberg.modular.organization.FolderDefinition
import io.github.alexanderwilhelmsenberg.modular.organization.HomePinRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    catalog: AppCatalog,
    onLaunch: (LaunchableApp) -> Unit,
    onRefresh: () -> Unit,
    onMakeDefault: () -> Unit,
    onOpenSettings: () -> Unit,
    showMakeDefault: Boolean = true,
    listState: LazyListState = rememberLazyListState(),
    orderedApps: List<LaunchableApp>? = null,
    searchQuery: String? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    showAppIcons: Boolean = true,
    wallpaperMode: Boolean = false,
    wallpaperDimmingPercent: Int = 35,
    featuredApps: List<LaunchableApp>? = null,
    pinnedAppKeys: Set<AppKey> = emptySet(),
    featuredMessage: String? = null,
    onOpenFeaturedSettings: (() -> Unit)? = null,
    notificationPreview: @Composable (LaunchableApp) -> Unit = {},
    featuredNeedsPermission: Boolean = false,
    onOpenFeaturedManagement: (() -> Unit)? = null,
    onPinApp: ((LaunchableApp, Boolean) -> Unit)? = null,
    onAppInfo: ((LaunchableApp) -> Unit)? = null,
    onUninstallApp: ((LaunchableApp) -> Unit)? = null,
    onRenameApp: ((LaunchableApp) -> Unit)? = null,
    onHideApp: ((LaunchableApp) -> Unit)? = null,
    alphabeticalSections: Boolean = true,
    homeResetToken: Int = 0,
    searchApps: List<LaunchableApp> = catalog.apps,
    pageTitle: String? = null,
    folders: List<FolderDefinition> = emptyList(),
    featuredFolders: List<FolderDefinition> = emptyList(),
    featuredPinOrder: List<HomePinRef> = emptyList(),
    onOpenFolder: (FolderDefinition) -> Unit = {},
    onEditFolder: (FolderDefinition) -> Unit = {},
    onFolderPress: (Boolean) -> Unit = {},
    onFolderBounds: (String, androidx.compose.ui.unit.IntRect) -> Unit = { _, _ -> },
    onOrganizeApp: ((LaunchableApp) -> Unit)? = null,
    onEditingChange: (Boolean) -> Unit = {},
    onAddCategoryApps: (() -> Unit)? = null,
    onStartCategorySorter: (() -> Unit)? = null,
    appRowContent: (@Composable (LaunchableApp, @Composable () -> Unit) -> Unit)? = null,
    listTopInset: Dp = 0.dp,
    iconForApp: @Composable (LaunchableApp) -> ImageBitmap? = { rememberAppIcon(it) },
    showChrome: Boolean = true,
    showAlphabetRail: Boolean = true,
    enableReachability: Boolean = true,
    externalJump: String? = null,
    externalJumpSerial: Int = 0,
    drawWallpaperScrim: Boolean = true,
    alphabetSide: AlphabetSide = AlphabetSide.RIGHT,
    reserveAlphabetGutter: Boolean = showAlphabetRail && pageTitle == null,
    twoColumnDrawer: Boolean = false,
    drawerHinge: DrawerHinge? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    val normalApps = remember(catalog.apps, orderedApps, locale) { homeOrderedApps(catalog.apps, orderedApps, locale) }
    val alphabeticalApps = remember(searchApps, locale) { homeOrderedApps(searchApps, null, locale) }
    var localQuery by rememberSaveable { mutableStateOf("") }
    val query = searchQuery ?: localQuery
    val searching = query.isNotBlank()
    val visibleApps = remember(normalApps, alphabeticalApps, query, locale) {
        if (query.isBlank()) normalApps else filterHomeApps(alphabeticalApps, query, locale)
    }
    val sectionBuilder = remember(locale) { HomeSectionBuilder(locale) }
    val pausedProfiles = remember(catalog.profiles) { catalog.profiles.filter { it.quietModeEnabled }.map { it.serialNumber }.toSet() }
    val hasPausedProfileApps = catalog.apps.any { it.key.profileSerial in pausedProfiles }
    val currentByKey = remember(catalog.apps) { catalog.apps.associateBy { it.key } }
    val safeFeatured = remember(featuredApps, currentByKey) {
        featuredApps?.mapNotNull { currentByKey[it.key] }?.distinctBy { it.key }
    }
    val drawerFolders = remember(folders, featuredFolders, featuredPinOrder) {
        mergedDrawerFolders(featuredFolders, folders, featuredPinOrder)
    }
    val useSections = alphabeticalSections && !searching
    val sections = remember(visibleApps, sectionBuilder, useSections) {
        if (useSections) sectionBuilder.sections(visibleApps) else emptyList()
    }
    val entries = remember(sections, visibleApps, safeFeatured, featuredMessage, featuredNeedsPermission, searching, useSections, hasPausedProfileApps, catalog.isRefreshing, catalog.lastError, showMakeDefault, drawerFolders, featuredPinOrder, pageTitle) {
        buildList {
            if (!searching && pageTitle != null) add(HomeListEntry.PageTitle(pageTitle))
            if (hasPausedProfileApps) add(HomeListEntry.Notice("paused-profile-notice", "Some apps are unavailable while a profile is paused."))
            if (catalog.lastError != null) add(HomeListEntry.Error)
            if (catalog.isRefreshing && normalApps.isEmpty() && catalog.lastError == null) add(HomeListEntry.Loading)
            else if (!searching && normalApps.isEmpty() && safeFeatured == null &&
                drawerFolders.isEmpty() && catalog.lastError == null) add(HomeListEntry.Empty)
            else if (visibleApps.isEmpty() && searching && catalog.lastError == null) add(HomeListEntry.NoResults)
            if (!searching) addAll(drawerSectionEntries(safeFeatured, drawerFolders, featuredPinOrder,
                showStatus = !featuredMessage.isNullOrBlank() || featuredNeedsPermission,
                sections = sections, unsectionedApps = if (useSections) emptyList() else visibleApps))
            else visibleApps.forEach { add(HomeListEntry.App(it)) }
            add(HomeListEntry.Actions)
        }
    }
    val alphabet = remember(sections, safeFeatured, drawerFolders) {
        (if (safeFeatured != null) listOf("★") else emptyList()) +
            (if (drawerFolders.isNotEmpty()) listOf("◇") else emptyList()) + sections.map { it.label }
    }
    val density = LocalDensity.current
    var viewportWidth by remember { mutableIntStateOf(0) }
    var viewportLeft by remember { mutableIntStateOf(0) }
    val geometry = if (viewportWidth > 0) with(density) {
        drawerGeometry(
            viewportWidth.toDp(),
            alphabetSide.takeIf { reserveAlphabetGutter && useSections && alphabet.isNotEmpty() },
            twoColumnDrawer && appRowContent == null,
            fontScale,
            drawerHinge?.let { (it.leftPx - viewportLeft).toDp() },
            drawerHinge?.let { (it.rightPx - viewportLeft).toDp() },
        )
    } else null
    val columns = geometry?.columns ?: 1
    val rows = remember(entries, columns) { drawerRows(entries, columns) }
    val rowIndices = remember(rows) {
        buildMap {
            rows.forEachIndexed { index, row ->
                put(row.first.id, index + 1)
                row.second?.let { put(it.id, index + 1) }
            }
        }
    }
    val headerIndices = remember(rows) {
        rows.mapIndexedNotNull { index, row ->
            (row.first as? HomeListEntry.Header)?.let { it.navigationKey to index + 1 }
        }.toMap()
    }
    var anchorableEntries by remember { mutableStateOf(rows) }
    SideEffect { if (!searching) anchorableEntries = rows }
    var savedColumnCount by rememberSaveable { mutableIntStateOf(1) }
    var widthAnchorId by rememberSaveable { mutableStateOf<String?>(null) }
    var widthAnchorOffset by rememberSaveable { mutableIntStateOf(0) }
    var restoredWidthAnchor by remember { mutableStateOf(false) }
    SideEffect {
        // A restored LazyListState index might have been measured using a different
        // column layout. Use the saved row key after the current window has a width.
        if (viewportWidth > 0 && !searching && (!restoredWidthAnchor || savedColumnCount != columns)) {
            val id = widthAnchorId
            val index = id?.let(rowIndices::get)
            if (id == null || index != null || !catalog.isRefreshing) {
                index?.let { listState.requestScrollToItem(it, widthAnchorOffset) }
                savedColumnCount = columns
                restoredWidthAnchor = true
            }
        }
    }
    LaunchedEffect(listState, viewportWidth > 0, searching, columns, rows) {
        if (viewportWidth <= 0 || searching) return@LaunchedEffect
        snapshotFlow {
            val first = listState.firstVisibleItemIndex
            val key = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == first }?.key as? String
            key to listState.firstVisibleItemScrollOffset
        }.collect { (key, offset) ->
            if (!restoredWidthAnchor || savedColumnCount != columns) return@collect
            if (key != null && rowIndices.containsKey(key)) {
                widthAnchorId = key
                widthAnchorOffset = offset
            } else if (key == "reachability-space") {
                widthAnchorId = null
                widthAnchorOffset = 0
            }
        }
    }
    val reachability = rememberSaveable(saver = Saver(save = { it.offsetPx }, restore = { HomeReachabilityState(it) })) { HomeReachabilityState() }
    var viewportHeight by remember { mutableIntStateOf(0) }
    var navigationTailEnabled by rememberSaveable { mutableStateOf(false) }
    var jump by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var jumpSerial by remember { mutableIntStateOf(0) }
    LaunchedEffect(externalJump, externalJumpSerial) {
        if (externalJump != null) {
            jumpSerial += 1
            jump = externalJump to jumpSerial
        } else if (externalJumpSerial > 0) {
            jump = null
            reachability.reset()
            navigationTailEnabled = false
        }
    }
    var savedAnchorIndex by rememberSaveable { mutableIntStateOf(-1) }
    var savedAnchorOffset by rememberSaveable { mutableIntStateOf(0) }
    var savedAnchorId by rememberSaveable { mutableStateOf<String?>(null) }
    var savedNavigationTailEnabled by rememberSaveable { mutableStateOf(false) }
    var previousQuery by remember { mutableStateOf(query) }
    var observedResetToken by rememberSaveable { mutableIntStateOf(homeResetToken) }
    val updateQuery: (String) -> Unit = { value ->
        // Capture before changing the list: LazyColumn can clamp its index during the same frame.
        if (query.isBlank() && value.isNotBlank()) {
            savedAnchorIndex = listState.firstVisibleItemIndex
            savedAnchorOffset = listState.firstVisibleItemScrollOffset
            savedAnchorId = anchorableEntries.getOrNull(savedAnchorIndex - 1)?.id
            savedNavigationTailEnabled = navigationTailEnabled
        }
        if (value.isNotBlank()) listState.requestScrollToItem(0)
        if (searchQuery == null) localQuery = value else onSearchQueryChange?.invoke(value)
    }
    LaunchedEffect(query) {
        val oldQuery = previousQuery
        if (query != oldQuery) {
            previousQuery = query
            if (oldQuery.isBlank() && query.isNotBlank()) {
                if (savedAnchorIndex < 0) {
                    savedAnchorIndex = listState.firstVisibleItemIndex
                    savedAnchorOffset = listState.firstVisibleItemScrollOffset
                    savedAnchorId = anchorableEntries.getOrNull(savedAnchorIndex - 1)?.id
                    savedNavigationTailEnabled = navigationTailEnabled
                }
                reachability.reset()
                navigationTailEnabled = false
                listState.requestScrollToItem(0)
            } else if (oldQuery.isNotBlank() && query.isBlank()) {
                navigationTailEnabled = savedNavigationTailEnabled
                androidx.compose.runtime.withFrameNanos { }
                val currentIndex = rowIndices[savedAnchorId]
                if (currentIndex != null) listState.requestScrollToItem(currentIndex, savedAnchorOffset)
                else if (savedAnchorIndex >= 0) listState.requestScrollToItem(savedAnchorIndex.coerceAtMost(rows.size), savedAnchorOffset)
                else listState.requestScrollToItem(0)
                savedAnchorIndex = -1
                savedAnchorId = null
                savedNavigationTailEnabled = false
            } else if (query.isNotBlank()) listState.requestScrollToItem(0)
        }
    }
    LaunchedEffect(homeResetToken) {
        if (homeResetToken != observedResetToken) {
            observedResetToken = homeResetToken
            updateQuery("")
            savedAnchorIndex = -1
            savedAnchorId = null
            savedNavigationTailEnabled = false
            previousQuery = ""
            reachability.reset()
            navigationTailEnabled = false
            withContext(Dispatchers.Main.immediate) { listState.scrollToItem(0) }
        }
    }
    LaunchedEffect(jump) {
        val target = jump ?: return@LaunchedEffect
        val index = headerIndices[target.first] ?: return@LaunchedEffect
        reachability.reset()
        navigationTailEnabled = true
        // Trailing room lets even the last header reach the top. Header heights
        // stay unchanged, so navigation never inserts a gap into the app list.
        withFrameNanos { }
        withContext(Dispatchers.Main.immediate) { listState.scrollToItem(index) }
    }
    var editing by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun endEditing() { editing = false; onEditingChange(false); keyboard?.hide(); focusManager.clearFocus() }
    BackHandler(enabled = editing) { endEditing() }

    Box(Modifier.fillMaxSize().background(if (wallpaperMode) Color.Transparent else MaterialTheme.colorScheme.background)) {
        if (wallpaperMode && drawWallpaperScrim) WallpaperHomeScrim(wallpaperDimmingPercent, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding().statusBarsPadding()) {
            Spacer(Modifier.height(listTopInset))
            Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged {
                viewportHeight = it.height
                viewportWidth = it.width
                reachability.setViewport(it.height)
            }.onGloballyPositioned {
                if (drawerHinge != null) viewportLeft = it.positionInWindow().x.roundToInt()
            }) {
                HomeAppList(
                    rows = rows,
                    geometry = geometry,
                    listState = listState,
                    reachability = reachability,
                    navigationTailSpacePx = if (navigationTailEnabled) viewportHeight else 0,
                    pausedProfiles = pausedProfiles,
                    showIcons = showAppIcons,
                    wallpaperMode = wallpaperMode,
                    pinnedKeys = pinnedAppKeys,
                    onPinApp = onPinApp,
                    onAppInfo = onAppInfo,
                    onUninstallApp = onUninstallApp,
                    onRenameApp = onRenameApp,
                    onHideApp = onHideApp,
                    onOrganizeApp = onOrganizeApp,
                    onOpenFolder = onOpenFolder,
                    onEditFolder = onEditFolder,
                    onFolderPress = onFolderPress,
                    onFolderBounds = onFolderBounds,
                    onAddCategoryApps = onAddCategoryApps,
                    onStartCategorySorter = onStartCategorySorter,
                    appRowContent = appRowContent,
                    onLaunch = { endEditing(); onLaunch(it) },
                    onRefresh = onRefresh,
                    onMakeDefault = onMakeDefault,
                    showMakeDefault = showMakeDefault,
                    catalogError = catalog.lastError,
                    isRefreshing = catalog.isRefreshing && normalApps.isNotEmpty(),
                    onOpenFeaturedSettings = onOpenFeaturedSettings,
                    notificationPreview = notificationPreview,
                    featuredNeedsPermission = featuredNeedsPermission,
                    onOpenFeaturedManagement = onOpenFeaturedManagement,
                    featuredMessage = featuredMessage,
                    iconForApp = iconForApp,
                    enableReachability = enableReachability,
                    bottomPadding = if (showChrome) 12.dp else 108.dp,
                )
                if (showAlphabetRail && pageTitle == null && useSections && alphabet.isNotEmpty()) AlphabetRail(
                    alphabet = alphabet,
                    populated = headerIndices.keys + if ("Folders" in headerIndices) setOf("◇") else emptySet(),
                    onSelect = { label -> jumpSerial += 1; jump = (if (label == "◇") "Folders" else label) to jumpSerial },
                    wallpaperMode = wallpaperMode,
                    side = alphabetSide,
                    currentSection = jump?.first,
                    modifier = Modifier.align(if (alphabetSide == AlphabetSide.LEFT)
                        AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight),
                )
            }
            if (showChrome) Box(Modifier.fillMaxWidth().background(if (wallpaperMode) Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.75f))) else Brush.verticalGradient(listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background)))) {
                HomeBottomControls(
                    query = query,
                    onQueryChange = updateQuery,
                    focusRequester = focusRequester,
                    onEditingChange = { editing = it; onEditingChange(it) },
                    onSearchAction = { endEditing() },
                    onOpenSettings = { endEditing(); onOpenSettings() },
                    wallpaperMode = wallpaperMode,
                )
            }
        }
    }
}
