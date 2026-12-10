package io.github.alexanderwilhelmsenberg.modular.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.alexanderwilhelmsenberg.modular.apps.AndroidLauncherShortcuts
import io.github.alexanderwilhelmsenberg.modular.apps.AppKey
import io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp
import io.github.alexanderwilhelmsenberg.modular.organization.*
import kotlinx.coroutines.launch

internal class PopupAccess(
    val shortcuts: AndroidLauncherShortcuts,
    val shortcutHost: Boolean,
    val trailingAccess: Boolean,
    val hasPopup: (AppKey) -> Boolean,
    val open: (PopupOwner) -> Unit,
    val edit: (PopupOwner) -> Unit,
    val showShortcuts: (LaunchableApp) -> Unit,
)

internal val LocalPopupAccess = compositionLocalOf<PopupAccess?> { null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LauncherActionSheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Text(title, Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            HorizontalDivider()
            content()
        }
    }
}

@Composable
internal fun PopupShortcutRows(
    app: LaunchableApp,
    shortcuts: AndroidLauncherShortcuts,
    onLaunch: (LauncherShortcut) -> Unit,
    onPin: (LauncherShortcut) -> Unit,
) {
    val actions by produceState<List<LauncherShortcut>?>(null, app.key, shortcuts) { value = shortcuts.list(app.key) }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
        val available = actions
        if (available.isNullOrEmpty()) item {
            Text(if (available == null) "Loading shortcuts…" else "No available shortcuts",
                Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(available.orEmpty(), key = { it.id }) { shortcut ->
            ActionLine(shortcut.lastLabel, onClick = { onLaunch(shortcut) }) {
                TextButton(onClick = { onPin(shortcut) }) { Text("Pin to pop-up") }
            }
        }
    }
}

@Composable
internal fun PopupItemRows(
    entries: List<PopupItem>,
    apps: List<LaunchableApp>,
    shortcuts: AndroidLauncherShortcuts,
    onSelect: (PopupItem) -> Unit,
) {
    val appByKey = remember(apps) { apps.associateBy { it.key } }
    val shortcutApps = remember(entries) { entries.filterIsInstance<PopupItem.Shortcut>().map { it.value.app }.distinct() }
    val hasShortcutHost = LocalPopupAccess.current?.shortcutHost == true
    val live by produceState(emptyMap<AppKey, Set<String>>(), shortcutApps, shortcuts, hasShortcutHost) {
        value = if (hasShortcutHost) shortcutApps.associateWith { key -> shortcuts.list(key).mapTo(HashSet()) { it.id } }
        else emptyMap()
    }
    for (item in entries) {
        val available = when (item) {
            is PopupItem.App -> appByKey[item.key]?.enabled == true
            is PopupItem.Shortcut -> hasShortcutHost && appByKey[item.value.app]?.enabled == true &&
                item.value.id in live[item.value.app].orEmpty()
        }
        ActionLine(popupItemLabel(item, appByKey), if (available) null else "Unavailable",
            onClick = if (available) ({ onSelect(item) }) else null)
    }
}

@Composable
internal fun PopupEditor(
    title: String,
    entries: List<PopupItem>,
    apps: List<LaunchableApp>,
    shortcuts: AndroidLauncherShortcuts,
    onSave: suspend (List<PopupItem>) -> Boolean,
    onDismiss: () -> Unit,
    widgetAction: (() -> Unit)? = null,
    widgetActionLabel: String = "Add widget",
) {
    var draft by remember { mutableStateOf(entries) }
    var adding by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val byKey = remember(apps) { apps.associateBy { it.key } }
    LauncherActionSheet("Edit ${title} pop-up", onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
            items(draft.size) { index ->
                val item = draft[index]
                ActionLine(popupItemLabel(item, byKey)) {
                    if (index > 0) TextButton(onClick = {
                        draft = draft.toMutableList().apply { add(index - 1, removeAt(index)) }
                    }, enabled = !busy) { Text("Up") }
                    TextButton(onClick = { draft = draft.filterIndexed { position, _ -> position != index } },
                        enabled = !busy) { Text("Remove") }
                }
            }
        }
        message?.let { Text(it, Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.error) }
        if (widgetAction != null) {
            TextButton(onClick = widgetAction, enabled = !busy && draft == entries,
                modifier = Modifier.padding(horizontal = 16.dp)) { Text(widgetActionLabel) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { adding = true }, enabled = !busy && draft.size < LauncherPopup.MAX_ITEMS) {
                Text("Add item")
            }
            TextButton(onClick = {
                busy = true
                scope.launch {
                    if (onSave(draft)) onDismiss()
                    else { message = "The layout changed. Reopen this editor and try again."; busy = false }
                }
            }, enabled = !busy) { Text("Done") }
        }
    }
    if (adding) LauncherActionPicker(apps, shortcuts, onChoose = { item ->
        val identity = popupItemIdentity(item)
        if (draft.none { popupItemIdentity(it) == identity }) draft = draft + item
        adding = false
    }, onDismiss = { adding = false })
}

internal fun popupItemIdentity(value: PopupItem): Any = when (value) {
    is PopupItem.App -> value.key
    is PopupItem.Shortcut -> value.value.app to value.value.id
}

@Composable
internal fun LauncherActionPicker(
    apps: List<LaunchableApp>,
    shortcuts: AndroidLauncherShortcuts,
    onChoose: (PopupItem) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var shortcutApp by remember { mutableStateOf<LaunchableApp?>(null) }
    val selected = shortcutApp
    AlertDialog(onDismissRequest = onDismiss, title = { Text(selected?.label ?: "Choose an app or shortcut") },
        text = {
            if (selected != null) {
                val available by produceState(emptyList<LauncherShortcut>(), selected.key) {
                    value = shortcuts.list(selected.key)
                }
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    if (available.isEmpty()) item { Text("No available shortcuts") }
                    items(available, key = { it.id }) {
                        ActionLine(it.lastLabel, onClick = { onChoose(PopupItem.Shortcut(it)) })
                    }
                }
            } else Column {
                OutlinedTextField(query, { query = it.take(160) }, singleLine = true, label = { Text("Find app") })
                val needle = remember(query) { searchText(query) }
                val matches = remember(apps, needle) { apps.filter { needle in searchText(it.label) } }
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(matches, key = { it.key.stableId }) { app ->
                        ActionLine(app.label, onClick = { onChoose(PopupItem.App(app.key)) }) {
                            TextButton(onClick = { shortcutApp = app }) { Text("Shortcuts") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (selected == null) onDismiss() else shortcutApp = null }) {
                Text(if (selected == null) "Cancel" else "Back")
            }
        })
}

@Composable
internal fun QuickActionSettings(
    current: QuickAction?,
    apps: List<LaunchableApp>,
    folders: List<FolderDefinition>,
    popups: List<LauncherPopup>,
    pages: List<ModuleHomePage>,
    shortcuts: AndroidLauncherShortcuts,
    save: (QuickAction?) -> Unit,
) {
    var picker by remember { mutableStateOf(false) }
    val byKey = remember(apps) { apps.associateBy { it.key } }
    fun name(owner: PopupOwner): String? = when (owner) {
        is PopupOwner.App -> byKey[owner.key]?.label
        is PopupOwner.Folder -> folders.firstOrNull { it.id == owner.id }?.name
    }
    val label = when (current) {
        null -> "Off"
        is QuickAction.Item -> popupItemLabel(current.item, byKey)
        is QuickAction.Popup -> name(current.owner) ?: "Unavailable pop-up"
        is QuickAction.Module -> pages.firstOrNull { it.placementId == current.placementId }?.name ?: "Unavailable page"
    }
    SettingsRow("App or shortcut", label, SettingsIcon.APPS, onClick = { picker = true })
    folders.forEach { folder ->
        SettingsRow(folder.name, "Folder pop-up", SettingsIcon.FOLDER,
            onClick = { save(QuickAction.Popup(PopupOwner.Folder(folder.id))) })
    }
    popups.mapNotNull { it.owner as? PopupOwner.App }.forEach { owner ->
        name(owner)?.let {
            SettingsRow(it, "App pop-up", SettingsIcon.APPS, onClick = { save(QuickAction.Popup(owner)) })
        }
    }
    pages.filter { it.enabled }.forEach { page ->
        SettingsRow(page.name, "Add-on Home page", SettingsIcon.ADDONS,
            onClick = { save(QuickAction.Module(page.placementId)) })
    }
    if (current != null) SettingsRow("Turn off Quick action", null, SettingsIcon.ADVANCED, onClick = { save(null) })
    if (picker) LauncherActionPicker(apps, shortcuts, onChoose = { save(QuickAction.Item(it)); picker = false },
        onDismiss = { picker = false })
}

internal fun popupItemLabel(item: PopupItem, apps: Map<AppKey, LaunchableApp>): String = when (item) {
    is PopupItem.App -> apps[item.key]?.label ?: item.key.packageName
    is PopupItem.Shortcut -> item.value.lastLabel
}

@Composable
private fun ActionLine(
    title: String,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
        .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        trailing()
    }
}
