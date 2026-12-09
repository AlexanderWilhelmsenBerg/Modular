package io.github.alexanderwilhelmsenberg.modular.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.alexanderwilhelmsenberg.modular.R
import io.github.alexanderwilhelmsenberg.modular.apps.rememberAppIcon
import io.github.alexanderwilhelmsenberg.modular.capabilities.LauncherSearchSource

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LauncherSearchResults(
    results: List<LauncherSearchResult>,
    selection: Int,
    onSelect: (LauncherSearchResult) -> Unit,
    modifier: Modifier = Modifier,
    showAppIcons: Boolean = true,
    emptyLabel: String = "No results",
    onAppActions: (io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp) -> Unit = {},
) {
    val list = rememberLazyListState()
    LaunchedEffect(selection, results) {
        if (results.isNotEmpty()) list.scrollToItem(selection.coerceIn(results.indices))
    }
    LazyColumn(
        modifier.background(MaterialTheme.colorScheme.background).testTag("launcher-search-results"),
        state = list, contentPadding = PaddingValues(vertical = 8.dp),
    ) {
        if (results.isEmpty()) item {
            Text(emptyLabel, Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        itemsIndexed(results, key = { _, result -> result.key }) { index, result ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .then(if (index == selection && selection > 0)
                        Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
                    .combinedClickable(onClick = { onSelect(result) },
                        onLongClick = if (result is LauncherSearchResult.App) ({ onAppActions(result.app) }) else null,
                        onLongClickLabel = "App actions")
                    .testTag(if (result is LauncherSearchResult.App) "app-row:${result.app.key.stableId}"
                        else "search-result:${result.key}")
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                    when (result) {
                        is LauncherSearchResult.App -> if (showAppIcons) rememberAppIcon(result.app)?.let {
                            Image(it, null, Modifier.fillMaxSize())
                        }
                        else -> Icon(painterResource(when (result) {
                            is LauncherSearchResult.Destination -> R.drawable.ic_home_settings
                            is LauncherSearchResult.Calculation -> R.drawable.ic_app_action_edit
                            is LauncherSearchResult.Contact -> R.drawable.ic_search_contact
                            else -> R.drawable.ic_home_search
                        }), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(result.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    result.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2) }
                }
            }
        }
    }
}

@Composable
internal fun SearchSourceSettings(
    webEnabled: Boolean,
    setWebEnabled: (Boolean) -> Unit,
    contactsEnabled: Boolean,
    toggleContacts: () -> Unit,
    trailingPopupAccess: Boolean,
    setTrailingPopupAccess: (Boolean) -> Unit,
) {
    SettingsRow(
        "Contacts", "Show matching names from your device in launcher search", SettingsIcon.APPS,
        Modifier.testTag("search-contacts"), onClick = toggleContacts,
        trailing = { androidx.compose.material3.Switch(contactsEnabled, null) },
    )
    SettingsRow(
        "Web search", "Send the query to your browser when you select Search the web", SettingsIcon.APPS,
        onClick = { setWebEnabled(!webEnabled) },
        trailing = { androidx.compose.material3.Switch(webEnabled, null) },
    )
    SettingsRow("App row pop-up button", "Show a button beside apps with a pop-up", SettingsIcon.APPS,
        onClick = { setTrailingPopupAccess(!trailingPopupAccess) },
        trailing = { androidx.compose.material3.Switch(trailingPopupAccess, null) })
}

@Composable
internal fun ProviderSearchSetting(source: LauncherSearchSource, enabled: Boolean, toggle: () -> Unit) {
    SettingsRow(source.name, "Show add-on actions. Send text only when you submit a search in this source.",
        SettingsIcon.ADDONS, Modifier.testTag("search-source:${source.stableId}"), onClick = toggle,
        trailing = { androidx.compose.material3.Switch(enabled, null) })
}
