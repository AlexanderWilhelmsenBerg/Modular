package io.github.alexanderwilhelmsenberg.modular.workspace

import io.github.alexanderwilhelmsenberg.modular.organization.PopupOwner
import kotlinx.serialization.Serializable

/** The anchor owns the grid cell. Paging changes which host view is attached to it. */
@Serializable
data class WorkspaceWidgetSlot(
    val id: String,
    val anchorId: String,
    val members: List<String>,
    val selected: String,
    val popup: PopupOwner? = null,
) {
    fun select(member: String): WorkspaceWidgetSlot {
        require(member in members)
        return copy(selected = member)
    }

    internal fun retaining(remaining: List<String>): WorkspaceWidgetSlot? {
        if (remaining.isEmpty()) return null
        val next = selected.takeIf { it in remaining } ?: members
            .drop(members.indexOf(selected) + 1).firstOrNull { it in remaining } ?: remaining.first()
        return copy(
            anchorId = anchorId.takeIf { it in remaining } ?: remaining.first(),
            members = remaining,
            selected = next,
        )
    }

    companion object {
        const val MAX_MEMBERS = 4

        fun single(widget: WorkspaceWidget, popup: PopupOwner? = null) =
            WorkspaceWidgetSlot(widget.placementId, widget.placementId, listOf(widget.placementId),
                widget.placementId, popup)
    }
}

internal fun visibleWorkspaceWidgets(
    widgets: List<WorkspaceWidget>,
    slots: List<WorkspaceWidgetSlot>,
): List<WorkspaceWidget> {
    val hidden = slots.flatMapTo(HashSet()) { slot ->
        if (slot.popup != null) slot.members else slot.members.filterNot { it == slot.anchorId }
    }
    return widgets.filterNot { it.placementId in hidden }
}

internal fun WorkspaceWidget.withLayoutOf(anchor: WorkspaceWidget): WorkspaceWidget = copy(
    pageId = anchor.pageId, heightDp = anchor.heightDp, span = anchor.span,
    paddingDp = anchor.paddingDp, columnSpan = anchor.columnSpan, rowSpan = anchor.rowSpan,
    gridColumn = anchor.gridColumn, gridRow = anchor.gridRow,
)

/** Keep the anchor in place while the page's existing first-fit algorithm positions former members. */
internal fun List<WorkspaceWidget>.unstack(slot: WorkspaceWidgetSlot): List<WorkspaceWidget> = map { widget ->
    if (widget.placementId != slot.anchorId && widget.placementId in slot.members)
        widget.copy(gridColumn = -1, gridRow = -1)
    else widget
}

/** Keep the original cell and order when its anchor is removed. */
internal fun retainedWidgetSlots(
    previous: List<WorkspaceWidget>,
    updated: List<WorkspaceWidget>,
    slots: List<WorkspaceWidgetSlot>,
): Pair<List<WorkspaceWidget>, List<WorkspaceWidgetSlot>> {
    val byId = updated.associateBy { it.placementId }
    val result = updated.toMutableList()
    val retained = slots.mapNotNull { slot ->
        val next = slot.retaining(slot.members.filter { it in byId }) ?: return@mapNotNull null
        if (next.anchorId != slot.anchorId) {
            val oldIndex = previous.indexOfFirst { it.placementId == slot.anchorId }
            val replacement = byId.getValue(next.anchorId)
            val anchor = previous[oldIndex]
            val previousSlots = previous.take(oldIndex).mapTo(HashSet()) { it.placementId }
            result.remove(replacement)
            val order = result.indexOfLast { it.placementId in previousSlots } + 1
            result.add(order, replacement.withLayoutOf(anchor))
        }
        next
    }
    return result to retained
}
