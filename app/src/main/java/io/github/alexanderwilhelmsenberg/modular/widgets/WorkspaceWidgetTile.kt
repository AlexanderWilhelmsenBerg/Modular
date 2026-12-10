package io.github.alexanderwilhelmsenberg.modular.widgets

import android.appwidget.AppWidgetProviderInfo
import android.appwidget.AppWidgetHostView
import android.os.Bundle
import android.widget.ImageView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import io.github.alexanderwilhelmsenberg.modular.ui.WidgetPickerGlances
import io.github.alexanderwilhelmsenberg.modular.ui.searchText
import io.github.alexanderwilhelmsenberg.modular.ui.workspaceGlanceChoices
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspaceWidget
import kotlin.math.roundToInt

/** Provider content owns its touch stream; edit controls live below it, never over it. */
@Composable
fun WorkspaceWidgetTile(
    controller: WorkspaceWidgetController,
    widget: WorkspaceWidget,
    editMode: Boolean,
    modifier: Modifier = Modifier,
    onLongPress: (() -> Unit)? = null,
) {
    val info = controller.providerInfo(widget)
    val limits = controller.layoutLimits(widget)
    val maxContentWidthDp = limits?.maxContentWidthDp ?: Int.MAX_VALUE
    val contentHeightDp = minOf(widget.heightDp, limits?.maxContentHeightDp ?: Int.MAX_VALUE)
    Column(modifier.fillMaxWidth().testTag("workspace-widget:${widget.appWidgetId}")) {
        if (info == null) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    if (widget.restoreProfileSerial != null) {
                        Text("Reconnect widget", style = MaterialTheme.typography.titleMedium)
                        Text(widget.provider.substringBefore('/'))
                        TextButton(onClick = { controller.reconnectWidget(widget) }) { Text("Set up widget") }
                    } else {
                        Text("Widget unavailable", style = MaterialTheme.typography.titleMedium)
                        Text("Its app may have been removed or updated. Remove it, then add it again if available.")
                    }
                    TextButton(onClick = { controller.removeWidget(widget.appWidgetId) }) { Text("Remove widget") }
                }
            }
        } else {
            key(widget.appWidgetId, widget.provider) {
                val density = LocalDensity.current.density
                var hostSize by remember { mutableStateOf(IntSize.Zero) }
                BoxWithConstraints(Modifier.fillMaxWidth().padding(widget.paddingDp.dp)) {
                    val contentWidth = minOf(maxWidth, maxContentWidthDp.dp)
                    AndroidView(
                        factory = { controller.hostView(widget).apply {
                            // Launcher padding belongs to the allocated cell. Android's
                            // AppWidgetHostView can otherwise add a second provider inset.
                            if (this is AppWidgetHostView) setPadding(0, 0, 0, 0)
                            if (this is EditableWidgetHostView) onEditRequested = onLongPress
                        } },
                        modifier = Modifier.width(contentWidth).height(contentHeightDp.dp)
                            .onSizeChanged { hostSize = it },
                        update = { view ->
                            if (view is EditableWidgetHostView) view.onEditRequested = onLongPress
                            if (view is AppWidgetHostView && hostSize.width > 0 && hostSize.height > 0) runCatching {
                                val widthDp = (hostSize.width / density).roundToInt().coerceAtLeast(1)
                                val heightDp = (hostSize.height / density).roundToInt().coerceAtLeast(1)
                                // This overload subtracts provider default padding from its
                                // arguments. Compensate because this host draws with zero
                                // padding and these are the measured content bounds.
                                val providerPadding = AppWidgetHostView.getDefaultPaddingForWidget(
                                    view.context, info.provider, null)
                                val widthWithDefaultPadding = widthDp +
                                    ((providerPadding.left + providerPadding.right) / density).roundToInt()
                                val heightWithDefaultPadding = heightDp +
                                    ((providerPadding.top + providerPadding.bottom) / density).roundToInt()
                                view.updateAppWidgetSize(Bundle(), widthWithDefaultPadding,
                                    heightWithDefaultPadding, widthWithDefaultPadding,
                                    heightWithDefaultPadding)
                            }
                        },
                    )
                }
            }
            if (editMode) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { controller.moveWidgetBy(widget.appWidgetId, -1) }) { Text("Move up") }
                    TextButton(onClick = { controller.moveWidgetBy(widget.appWidgetId, 1) }) { Text("Move down") }
                }
                if (info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { controller.resizeWidget(widget.appWidgetId, -48) }) { Text("Shorter") }
                        TextButton(onClick = { controller.resizeWidget(widget.appWidgetId, 48) }) { Text("Taller") }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (info.configure != null)
                        TextButton(onClick = { controller.reconfigureWidget(widget.appWidgetId) }) { Text("Configure") }
                    TextButton(onClick = { controller.removeWidget(widget.appWidgetId) }) { Text("Remove") }
                }
            }
        }
    }
}

@Composable
internal fun WidgetProviderPicker(
    controller: WorkspaceWidgetController,
    glances: WidgetPickerGlances?,
) {
    if (controller.pendingRecovery) {
        AlertDialog(
            onDismissRequest = controller::dismissPendingRecovery,
            title = { Text("Widget setup in progress") },
            text = { Text("Finish the current widget setup, or cancel it before adding another widget.") },
            confirmButton = { TextButton(onClick = controller::cancelPendingWidgetSetup) { Text("Cancel setup") } },
            dismissButton = { TextButton(onClick = controller::dismissPendingRecovery) { Text("Keep setup") } },
        )
        return
    }
    val page = controller.pickerPageId ?: return
    val pm = controller.context().packageManager
    val widgets = remember(controller, page) {
        val appLabels = mutableMapOf<String, String>()
        controller.providers().map { info ->
            val packageName = info.provider.packageName
            val app = appLabels.getOrPut(packageName) {
                runCatching { pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString() }
                    .getOrDefault(packageName)
            }
            val label = runCatching { info.loadLabel(pm).orEmpty() }.getOrDefault("").ifBlank { app }
            WidgetPickerEntry(app, label, searchText("$app $label $packageName"), info)
        }
    }
    var search by rememberSaveable(page) { mutableStateOf("") }
    val query = searchText(search.trim())
    val groups = remember(widgets, query) { widgets.filter { query in it.searchable }.groupBy { it.app } }
    val listState = rememberLazyListState()
    LaunchedEffect(query) { listState.scrollToItem(0) }

    AlertDialog(
        onDismissRequest = controller::dismissPicker,
        title = { Text("Add widget") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search widgets") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("widget-picker-search"),
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).testTag("widget-provider-list"),
                    state = listState,
                ) {
                    val hasGlanceChoices = glances?.let { workspaceGlanceChoices(it, query) } == true
                    if (groups.isEmpty() && !hasGlanceChoices) {
                        item {
                            Text(if (query.isEmpty()) "No installed widgets are available." else "No matching widgets.")
                        }
                    }
                    groups.forEach { (app, appWidgets) ->
                        item(key = "app:$app") {
                            Text(app, style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                        }
                        items(appWidgets, key = { "${it.info.profile}:${it.info.provider.flattenToString()}" }) { entry ->
                            WidgetPickerRow(entry, controller)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = controller::dismissPicker) { Text(if (glances != null) "Done" else "Cancel") }
        },
    )
}

private data class WidgetPickerEntry(
    val app: String,
    val label: String,
    val searchable: String,
    val info: AppWidgetProviderInfo,
)

@Composable
private fun WidgetPickerRow(entry: WidgetPickerEntry, controller: WorkspaceWidgetController) {
    val widgetLabel = entry.label
    val info = entry.info
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AndroidView(factory = { viewContext ->
            ImageView(viewContext).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                val density = viewContext.resources.displayMetrics.densityDpi
                val preview = runCatching { info.loadPreviewImage(viewContext, density) }.getOrNull()
                setImageDrawable(preview ?: runCatching { info.loadIcon(viewContext, density) }.getOrNull())
                contentDescription = "$widgetLabel preview"
            }
        }, modifier = Modifier.width(64.dp).height(64.dp))
        Column(Modifier.weight(1f)) {
            Text(widgetLabel, style = MaterialTheme.typography.titleSmall)
            Text("At least ${controller.pxToDp(info.minWidth)} × ${controller.pxToDp(info.minHeight)} dp",
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { controller.chooseProvider(info) },
                modifier = Modifier.testTag("widget-provider:${info.provider.flattenToString()}")) {
                Text("Add $widgetLabel")
            }
        }
    }
}
