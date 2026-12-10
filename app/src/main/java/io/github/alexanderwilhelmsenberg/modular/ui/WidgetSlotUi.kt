package io.github.alexanderwilhelmsenberg.modular.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.alexanderwilhelmsenberg.modular.widgets.WIDGET_STACK_CONTROLS_DP
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspaceWidget
import io.github.alexanderwilhelmsenberg.modular.workspace.WidgetGridCell
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspaceWidgetSlot
import io.github.alexanderwilhelmsenberg.modular.workspace.withLayoutOf
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
internal fun WidgetSlotSurface(
    slot: WorkspaceWidgetSlot,
    anchor: WorkspaceWidget,
    widgets: Map<String, WorkspaceWidget>,
    onSelect: (String, String) -> Unit,
    onLongPress: () -> Unit,
    widgetContent: @Composable (WorkspaceWidget, () -> Unit) -> Unit,
) {
    val active = widgets[slot.selected] ?: anchor
    if (slot.members.size == 1) {
        widgetContent(active.withLayoutOf(anchor), onLongPress)
        return
    }
    val index = slot.members.indexOf(active.placementId).coerceAtLeast(0)
    val widgetHeight = (anchor.heightDp - WIDGET_STACK_CONTROLS_DP).coerceAtLeast(1)
    fun page(delta: Int) {
        val next = (index + delta).coerceIn(slot.members.indices)
        if (next != index) onSelect(slot.id, slot.members[next])
    }
    Column(Modifier.fillMaxWidth().testTag("widget-stack:${slot.id}")) {
        Box(Modifier.fillMaxWidth().height((widgetHeight + anchor.paddingDp * 2).dp).clipToBounds()) {
            key(active.placementId) {
                widgetContent(active.withLayoutOf(anchor).copy(heightDp = widgetHeight), onLongPress)
            }
        }
        Row(Modifier.fillMaxWidth().height(WIDGET_STACK_CONTROLS_DP.dp)
            .background(MaterialTheme.colorScheme.surface)
            .pointerInput(slot.id, index, slot.members) {
                var displacement = 0f
                detectHorizontalDragGestures(
                    onDragStart = { displacement = 0f },
                    onDragEnd = {
                        if (abs(displacement) >= 16.dp.toPx()) page(if (displacement < 0) 1 else -1)
                    },
                ) { change, amount ->
                    change.consume()
                    displacement += amount
                }
            }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { page(-1) }, enabled = index > 0,
                modifier = Modifier.weight(1f).semantics { contentDescription = "Previous widget" }) {
                Text("‹", style = MaterialTheme.typography.titleLarge)
            }
            Text("${index + 1}/${slot.members.size}", style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.semantics { contentDescription = "Widget ${index + 1} of ${slot.members.size}" })
            IconButton(onClick = { page(1) }, enabled = index < slot.members.lastIndex,
                modifier = Modifier.weight(1f).semantics { contentDescription = "Next widget" }) {
                Text("›", style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
internal fun WidgetSlotEditor(
    slot: WorkspaceWidgetSlot,
    label: (String) -> String,
    onAdd: () -> Unit,
    previewUnstack: (WorkspaceWidgetSlot) -> List<WidgetGridCell>,
    onSave: suspend (WorkspaceWidgetSlot, List<String>, Boolean) -> Result<Unit>,
    onDismiss: () -> Unit,
) {
    var draft by remember(slot.id) { mutableStateOf(slot.members) }
    var unstack by remember(slot.id) { mutableStateOf(false) }
    var busy by remember(slot.id) { mutableStateOf(false) }
    var error by remember(slot.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (slot.popup != null) "Pop-up widgets" else "Edit widget stack") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                for ((index, member) in draft.withIndex()) {
                    Text(label(member), style = MaterialTheme.typography.titleSmall)
                    Row {
                        TextButton(onClick = { draft = draft.toMutableList().apply { add(index - 1, removeAt(index)) } },
                            enabled = index > 0 && !busy && !unstack,
                            modifier = Modifier.semantics { contentDescription = "Move ${label(member)} up" }) { Text("Up") }
                        TextButton(onClick = { draft = draft - member }, enabled = !busy && !unstack,
                            modifier = Modifier.semantics { contentDescription = "Remove ${label(member)}" }) { Text("Remove") }
                    }
                }
                if (draft.isEmpty()) Text("Done will remove this widget slot.")
                if (unstack) {
                    Text("Placement after unstacking", style = MaterialTheme.typography.titleSmall)
                    previewUnstack(slot).forEach { cell ->
                        Text("${label(cell.widget.placementId)} · Row ${cell.row + 1}, column ${cell.column + 1}")
                    }
                }
                if (draft == slot.members && !unstack) {
                    TextButton(onClick = onAdd, enabled = !busy && draft.size < WorkspaceWidgetSlot.MAX_MEMBERS) {
                        Text("Add widget")
                    }
                    if (slot.popup == null && draft.size > 1) {
                        TextButton(onClick = { unstack = true }, enabled = !busy) { Text("Unstack") }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                busy = true
                scope.launch {
                    onSave(slot, draft, unstack).onSuccess { onDismiss() }
                        .onFailure { error = it.message ?: "Could not save widget changes"; busy = false }
                }
            }, enabled = !busy) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}
