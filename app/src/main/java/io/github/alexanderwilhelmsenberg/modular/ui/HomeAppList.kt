package io.github.alexanderwilhelmsenberg.modular.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp
import io.github.alexanderwilhelmsenberg.modular.apps.AppKey
import io.github.alexanderwilhelmsenberg.modular.organization.FolderDefinition

internal sealed interface HomeListEntry {
    val id: String
    data class Header(val label: String, val navigationKey: String = label) : HomeListEntry {
        override val id = "header:$navigationKey"
    }
    data class App(val app: LaunchableApp, val featured: Boolean = false) : HomeListEntry {
        override val id = (if (featured) "featured:" else "app:") + app.key.stableId
    }
    data class Notice(override val id: String, val message: String) : HomeListEntry
    data class Folder(val folder: FolderDefinition) : HomeListEntry { override val id = "folder:${folder.id}" }
    data class PageTitle(val title: String) : HomeListEntry { override val id = "page-title" }
    data object Error : HomeListEntry { override val id = "catalog-error" }
    data object Loading : HomeListEntry { override val id = "catalog-loading" }
    data object Empty : HomeListEntry { override val id = "catalog-empty" }
    data object NoResults : HomeListEntry { override val id = "search-no-results" }
    data object FeaturedEmpty : HomeListEntry { override val id = "featured-empty" }
    data object FeaturedStatus : HomeListEntry { override val id = "featured-status" }
    data object Actions : HomeListEntry { override val id = "home-actions" }
}

internal data class HomeListRow(val first: HomeListEntry, val second: HomeListEntry.App? = null) {
    val id: String get() = first.id
}

/** Headers, folders, and status rows keep their own row and preserve section boundaries. */
internal fun drawerRows(entries: List<HomeListEntry>, columns: Int): List<HomeListRow> = buildList {
    var position = 0
    while (position < entries.size) {
        val first = entries[position++]
        val second = if (columns == 2 && first is HomeListEntry.App) {
            (entries.getOrNull(position) as? HomeListEntry.App)?.takeIf { it.featured == first.featured }
        } else null
        add(HomeListRow(first, second))
        if (second != null) position++
    }
}

@Composable
private fun DrawerRowContent(
    row: HomeListRow,
    geometry: DrawerGeometry?,
    content: @Composable (HomeListEntry) -> Unit,
) {
    if (geometry == null) {
        content(row.first)
        return
    }
    val mirror = LocalLayoutDirection.current == LayoutDirection.Rtl
    val first = if (row.first is HomeListEntry.App) {
        if (mirror) geometry.right ?: geometry.left else geometry.left
    } else geometry.section
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.absoluteOffset(x = first.left).width(first.width)) { content(row.first) }
        if (row.second != null && geometry.right != null) {
            val second = if (mirror) geometry.left else geometry.right
            Box(Modifier.absoluteOffset(x = second.left).width(second.width)) { content(row.second) }
        }
    }
}

@Composable
internal fun HomeAppList(
    rows: List<HomeListRow>,
    geometry: DrawerGeometry?,
    listState: LazyListState,
    reachability: HomeReachabilityState,
    navigationTailSpacePx: Int,
    pausedProfiles: Set<Long>,
    showIcons: Boolean,
    wallpaperMode: Boolean,
    pinnedKeys: Set<AppKey>,
    onPinApp: ((LaunchableApp, Boolean) -> Unit)?,
    onAppInfo: ((LaunchableApp) -> Unit)?,
    onUninstallApp: ((LaunchableApp) -> Unit)?,
    onRenameApp: ((LaunchableApp) -> Unit)?,
    onHideApp: ((LaunchableApp) -> Unit)?,
    onLaunch: (LaunchableApp) -> Unit,
    onRefresh: () -> Unit,
    onMakeDefault: () -> Unit,
    showMakeDefault: Boolean,
    catalogError: String?,
    isRefreshing: Boolean,
    onOpenFeaturedSettings: (() -> Unit)?,
    notificationPreview: @Composable (LaunchableApp) -> Unit = {},
    featuredNeedsPermission: Boolean,
    onOpenFeaturedManagement: (() -> Unit)?,
    featuredMessage: String?,
    iconForApp: @Composable (LaunchableApp) -> ImageBitmap?,
    onOrganizeApp: ((LaunchableApp) -> Unit)? = null,
    onOpenFolder: (FolderDefinition) -> Unit = {},
    onEditFolder: (FolderDefinition) -> Unit = {},
    onFolderPress: (Boolean) -> Unit = {},
    onFolderBounds: (String, androidx.compose.ui.unit.IntRect) -> Unit = { _, _ -> },
    onAddCategoryApps: (() -> Unit)? = null,
    onStartCategorySorter: (() -> Unit)? = null,
    appRowContent: (@Composable (LaunchableApp, @Composable () -> Unit) -> Unit)? = null,
    modifier: Modifier = Modifier,
    enableReachability: Boolean = true,
    bottomPadding: androidx.compose.ui.unit.Dp = 12.dp,
) {
    val foreground = if (wallpaperMode) Color.White else MaterialTheme.colorScheme.onSurface
    val trailingLabelPadding = if (geometry == null) 52.dp else 8.dp
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("home-list").then(if (enableReachability) Modifier.nestedScroll(remember(reachability, listState) { reachability.nestedScroll(listState) }) else Modifier),
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding),
    ) {
        item(key = "reachability-space") { Spacer(Modifier.height(with(androidx.compose.ui.platform.LocalDensity.current) { reachability.offsetPx.toDp() })) }
        items(rows, key = { it.id }) { row ->
            DrawerRowContent(row, geometry) { entry ->
            when (entry) {
                is HomeListEntry.Header -> {
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(54.dp).testTag("section-container:${entry.navigationKey}"), contentAlignment = AbsoluteAlignment.BottomLeft) {
                        val start = (maxWidth * 0.126f).coerceAtLeast(16.dp)
                        Text(if (entry.label == "★") "Most Used" else entry.label,
                            Modifier.absoluteOffset(x = start).padding(bottom = 6.dp).testTag("section:${entry.navigationKey}"), color = foreground, fontSize = 22.sp, fontWeight = FontWeight.Medium, style = if (wallpaperMode) TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1f), 4f)) else TextStyle.Default)
                    }
                }
                is HomeListEntry.App -> {
                    val app = entry.app
                    val quiet = app.key.profileSerial in pausedProfiles
                    val icon = if (showIcons) iconForApp(app) else null
                    val appRow: @Composable () -> Unit = { HomeAppRow(
                        app = app,
                        enabled = app.enabled && !quiet,
                        unavailabilityReason = if (quiet) "Profile paused" else null,
                        showIcon = showIcons,
                        icon = icon,
                        wallpaperMode = wallpaperMode,
                        pinned = app.key in pinnedKeys,
                        onPinApp = onPinApp,
                        onAppInfo = onAppInfo,
                        onUninstallApp = onUninstallApp,
                        onRenameApp = onRenameApp,
                        onHideApp = onHideApp,
                        onOrganizeApp = onOrganizeApp,
                        trailingLabelPadding = trailingLabelPadding,
                        onClick = { onLaunch(app) },
                    ) }
                    Column {
                        if (appRowContent != null) appRowContent(app, appRow) else appRow()
                        if (entry.featured && app.enabled && !quiet) notificationPreview(app)
                    }
                }
                is HomeListEntry.Folder -> FolderShortcut(
                    entry.folder, wallpaperMode, onOpenFolder, onEditFolder, onFolderPress, onFolderBounds,
                    trailingLabelPadding = trailingLabelPadding,
                )
                is HomeListEntry.PageTitle -> Text(entry.title, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), color = foreground, style = MaterialTheme.typography.titleLarge)
                is HomeListEntry.Notice -> Text(entry.message, Modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = foreground.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
                HomeListEntry.Error -> Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Apps could not be loaded", color = foreground, style = MaterialTheme.typography.titleMedium)
                    Text(catalogError.orEmpty(), color = MaterialTheme.colorScheme.error)
                    Button(onClick = onRefresh, modifier = Modifier.testTag("home-retry").semantics { contentDescription = "Retry loading apps" }) { Text("Retry") }
                }
                HomeListEntry.Loading -> Column(Modifier.fillMaxWidth().padding(24.dp)) { CircularProgressIndicator(); Text("Loading apps…", color = foreground) }
                HomeListEntry.Empty -> Column(Modifier.fillMaxWidth().padding(24.dp)) {
                    Text("No apps available", color = foreground)
                    if (onAddCategoryApps != null) Button(onClick = onAddCategoryApps) { Text("Add apps") }
                    if (onStartCategorySorter != null) Button(onClick = onStartCategorySorter) { Text("Start Mega Sorter") }
                }
                HomeListEntry.NoResults -> Text("No matching apps", Modifier.fillMaxWidth().padding(24.dp), color = foreground)
                HomeListEntry.FeaturedEmpty -> Column(Modifier.fillMaxWidth().padding(start = 52.dp, end = 56.dp, top = 8.dp, bottom = 20.dp)) {
                    Text(featuredMessage ?: "Pin apps to show them here", color = foreground)
                    if (onOpenFeaturedSettings != null) Button(onClick = onOpenFeaturedSettings, modifier = Modifier.testTag("featured-settings")) { Text("Pin apps") }
                    if (featuredNeedsPermission && onOpenFeaturedManagement != null) Button(onClick = onOpenFeaturedManagement, modifier = Modifier.testTag("featured-permission")) { Text("Enable usage access") }
                }
                HomeListEntry.FeaturedStatus -> Column(Modifier.fillMaxWidth().padding(start = 52.dp, end = 56.dp, top = 8.dp, bottom = 16.dp)) {
                    Text(featuredMessage ?: "Enable usage access to see suggested apps", color = foreground)
                    if (onOpenFeaturedSettings != null) Button(onClick = onOpenFeaturedSettings, modifier = Modifier.testTag("featured-settings")) { Text("Settings") }
                    if (featuredNeedsPermission && onOpenFeaturedManagement != null) Button(onClick = onOpenFeaturedManagement, modifier = Modifier.testTag("featured-permission")) { Text("Enable usage access") }
                }
                HomeListEntry.Actions -> Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    if (isRefreshing) Text("Updating apps…", color = foreground, style = MaterialTheme.typography.bodySmall)
                    if (showMakeDefault) Button(onClick = onMakeDefault, modifier = Modifier.fillMaxWidth().testTag("home-make-default").semantics { contentDescription = "Make Modular the default launcher" }) { Text("Make default") }
                }
            }
            }
        }
        // Trailing space allows the last section's header to reach the upper third during a rail jump.
        item(key = "navigation-tail-space") {
            Spacer(Modifier.height(if (navigationTailSpacePx > 0)
                with(androidx.compose.ui.platform.LocalDensity.current) { navigationTailSpacePx.toDp() }
                else 16.dp))
        }
    }
}
