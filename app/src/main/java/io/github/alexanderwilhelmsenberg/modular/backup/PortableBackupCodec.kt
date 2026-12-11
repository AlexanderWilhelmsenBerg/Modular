package io.github.alexanderwilhelmsenberg.modular.backup

import io.github.alexanderwilhelmsenberg.modular.workspace.MAX_HOME_PADDING_DP

import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspaceWidgetSlot
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.CharacterCodingException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal object PortableBackupCodec {
    const val MAX_BYTES = 6 * 1024 * 1024
    private const val MAX_DEPTH = 16
    private val json = Json { encodeDefaults = true }
    private val digest = Regex("[0-9a-f]{64}")

    fun encode(backup: PortableBackup): ByteArray {
        validate(backup)
        return json.encodeToString(backup).encodeToByteArray().also {
            require(it.size <= MAX_BYTES) { "Backup is too large" }
        }
    }

    /** Reads a picker stream without trusting its advertised size. The caller closes it. */
    fun read(input: InputStream): PortableBackup {
        val buffer = ByteArray(16 * 1024)
        val bytes = ByteArrayOutputStream()
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            require(bytes.size() + count <= MAX_BYTES) { "Backup is too large" }
            bytes.write(buffer, 0, count)
        }
        return decode(bytes.toByteArray())
    }

    fun decode(bytes: ByteArray): PortableBackup {
        require(bytes.size in 1..MAX_BYTES) { "Backup is empty or too large" }
        val text = try {
            bytes.decodeToString(throwOnInvalidSequence = true)
        } catch (failure: CharacterCodingException) {
            throw IllegalArgumentException("Backup is not UTF-8", failure)
        }
        checkNesting(text)
        val backup = try {
            json.decodeFromString<PortableBackup>(text)
        } catch (_: SerializationException) {
            throw IllegalArgumentException("Backup has an unsupported or invalid format")
        }
        validate(backup)
        return backup
    }

    private fun validate(backup: PortableBackup) {
        require(backup.format == BACKUP_FORMAT && backup.version in 1..BACKUP_VERSION) {
            "Unsupported backup version"
        }
        require(backup.version >= 3 || backup.appearance.themeStudio == null) {
            "Theme Studio presets require backup version 3"
        }
        require(backup.version >= 4 || !backup.home.hasCustomHomeInsets) { "Home navigation and padding settings require backup version 4" }
        require(backup.createdAtEpochMillis in 0L..253_402_300_799_999L) { "Invalid backup date" }
        val profileIds = uniqueIds(backup.profiles.map { it.id }, 32)
        require(backup.profiles.count { it.primary } == 1) { "Invalid backup profiles" }
        val categories = uniqueIds(backup.categories.map { it.id }, 64)
        val folders = uniqueIds(backup.folders.map { it.id }, 128)
        val widgetPages = uniqueIds(backup.widgetPages.map { it.id }, 32)
        val modulePages = backup.modulePages.map { it.id }
        require(unique(modulePages, 16)) { "Invalid or duplicate add-on placements" }
        validateNames(backup.categories.map { it.name })
        validateNames(backup.folders.map { it.name })
        validateNames(backup.widgetPages.map { it.name })

        val expectedPages = setOf(BackupPage.Home) + categories.map(BackupPage::Category) +
            widgetPages.map(BackupPage::Widget) + modulePages.map(BackupPage::Module)
        require(backup.pageOrder.size == expectedPages.size && backup.pageOrder.toSet() == expectedPages) {
            "Invalid page order"
        }
        require(backup.memberships.size <= 20_000 &&
            backup.memberships.distinctBy { it.categoryId to it.app }.size == backup.memberships.size &&
            backup.memberships.all { it.categoryId in categories }) { "Invalid category memberships" }
        require(backup.appPresentation.size <= 20_000 &&
            backup.appPresentation.distinctBy { it.app }.size == backup.appPresentation.size &&
            backup.appPresentation.all { it.alias == null || validText(it.alias, 100) }) {
            "Invalid app customizations"
        }
        require(backup.folders.all { validText(it.iconId, 128) && unique(it.apps, 2_000) }) { "Invalid folders" }
        require(backup.mostUsed.days in 1..30 && backup.mostUsed.suggestedCount in 0..20 &&
            unique(backup.mostUsed.pins, 50) &&
            backup.mostUsed.pins.filterIsInstance<BackupPin.Folder>().all { it.id in folders }) { "Invalid Most Used" }
        require(backup.home.valid() && backup.appearance.wallpaperDimming in 0..80 &&
            backup.appearance.themeStudio?.valid() != false) { "Invalid Home or appearance settings" }
        require(backup.referencedApps().all { it.profileId in profileIds && it.component.valid() }) {
            "Invalid app reference"
        }
        require(backup.modulePages.all {
            // Older Home pages used the entire flattened component as their placement ID.
            (validText(it.id, 128) || (it.id.length <= 512 && it.id == it.component.flattened())) &&
                it.component.valid() && validText(it.name, 120) && validText(it.providerId, 160) &&
                unique(it.signingDigests, 6) && it.signingDigests.all(digest::matches)
        }) { "Invalid add-on placement" }
        require(backup.version >= 2 || backup.popups.isEmpty() && backup.quickAction == null) {
            "Pop-ups require backup format 2"
        }
        require(backup.popups.size <= 128 && backup.popups.distinctBy { it.owner }.size == backup.popups.size &&
            backup.popups.all { popup ->
                popup.owner.valid() && popup.items.size in 1..24 && popup.items.all { it.valid() } &&
                    popup.items.distinctBy {
                        when (it) {
                            is BackupPopupItem.App -> it.app
                            is BackupPopupItem.Shortcut -> it.app to it.id
                        }
                    }.size == popup.items.size
            }) { "Invalid pop-up actions" }
        require(when (val action = backup.quickAction) {
            null -> true
            is BackupQuickAction.Item -> action.item.valid()
            is BackupQuickAction.Popup -> action.owner.valid()
            is BackupQuickAction.Module -> validText(action.id, 512)
        }) { "Invalid Quick action" }
        require(backup.widgets.size <= 128 && backup.widgets.all { widget ->
            (widget.page == BackupPage.Home ||
                (widget.page is BackupPage.Widget && widget.page.id in widgetPages)) &&
                (widget.profileId == null || widget.profileId in profileIds) &&
                widget.provider.valid() && widget.heightDp in 48..2_048 && widget.legacySpan in 1..2 &&
                widget.paddingDp in 0..32 && widget.columnSpan in 0..12 && widget.rowSpan in 0..32 &&
                widget.gridColumn in -1..11 && widget.gridRow in -1..256
        }) { "Invalid widget placement" }
        val identifiedWidgets = backup.widgets.filter { it.placementId != null }
        val widgetIds = identifiedWidgets.associateBy { it.placementId }
        val idPattern = Regex("[A-Za-z0-9_-]{1,64}")
        val slotMembers = backup.widgetSlots.flatMap { it.members }
        val popupSlots = backup.widgetSlots.mapNotNull { it.popup }
        require((backup.version >= 3 || backup.widgetSlots.isEmpty() && identifiedWidgets.isEmpty()) &&
            widgetIds.size == identifiedWidgets.size &&
            identifiedWidgets.all { idPattern.matches(it.placementId.orEmpty()) } &&
            slotMembers.distinct().size == slotMembers.size &&
            backup.widgetSlots.distinctBy { it.id }.size == backup.widgetSlots.size &&
            popupSlots.distinct().size == popupSlots.size &&
            backup.widgetSlots.all { slot ->
                val page = widgetIds[slot.anchorId]?.page
                idPattern.matches(slot.id) && page != null &&
                    slot.members.size in 1..WorkspaceWidgetSlot.MAX_MEMBERS &&
                    slot.anchorId in slot.members && slot.selected in slot.members &&
                    (slot.id !in widgetIds || slot.id in slot.members) &&
                    slot.members.all { widgetIds[it]?.page == page } &&
                    when (val owner = slot.popup) {
                        null -> true
                        is BackupPopupOwner.App -> owner.app.profileId in profileIds &&
                            owner.app.component.valid() && page == BackupPage.Home
                        is BackupPopupOwner.Folder -> owner.id in folders && page == BackupPage.Home
                    }
            }) { "Invalid widget slots" }
    }

    private fun BackupPopupOwner.valid(): Boolean = when (this) {
        is BackupPopupOwner.App -> true
        is BackupPopupOwner.Folder -> validText(id, 128)
    }

    private fun BackupPopupItem.valid(): Boolean = when (this) {
        is BackupPopupItem.App -> true
        is BackupPopupItem.Shortcut -> id.length in 1..256 && id.none(Char::isISOControl) && validText(label, 160)
    }

    private fun BackupHome.valid(): Boolean =
        sectionOrder.size == BackupHomeSection.entries.size && sectionOrder.toSet() == BackupHomeSection.entries.toSet() &&
            widgetAreaWidthPercent in 50..100 && widgetMarginDp in 0..48 && widgetGapDp in 0..48 &&
            gridColumnCount in 1..12 && gridRowHeightDp in 32..256 && unique(listeningApps, 64) &&
            homeHorizontalPaddingDp in 0..MAX_HOME_PADDING_DP && homeVerticalPaddingDp in 0..MAX_HOME_PADDING_DP

    private fun BackupComponent.valid(): Boolean =
        packageName.length in 1..255 && className.length in 1..512 &&
            listOf(packageName, className).all { name ->
                name.all { it.isLetterOrDigit() || it == '.' || it == '_' || it == '$' }
            }

    private fun uniqueIds(ids: List<String>, limit: Int): Set<String> {
        require(unique(ids, limit) && ids.all { validText(it, 128) }) { "Invalid or duplicate backup IDs" }
        return ids.toSet()
    }

    private fun validateNames(names: List<String>) {
        require(names.all { validText(it, 60) } && names.toSet().size == names.size) {
            "Invalid or duplicate names"
        }
    }

    private fun validText(text: String, limit: Int): Boolean =
        text.isNotBlank() && text == text.trim() && text.none(Char::isISOControl) &&
            text.codePointCount(0, text.length) <= limit

    private fun <T> unique(values: List<T>, limit: Int): Boolean = values.size <= limit && values.toSet().size == values.size

    /** Reject hostile nesting before the serializer reads any recursive structures. */
    private fun checkNesting(text: String) {
        var depth = 0
        var quoted = false
        var escaped = false
        for (character in text) {
            if (quoted) {
                if (escaped) escaped = false
                else if (character == '\\') escaped = true
                else if (character == '"') quoted = false
                continue
            }
            when (character) {
                '"' -> quoted = true
                '{', '[' -> require(++depth <= MAX_DEPTH) { "Backup is too deeply nested" }
                '}', ']' -> require(--depth >= 0) { "Invalid backup structure" }
            }
        }
        require(depth == 0 && !quoted) { "Invalid backup structure" }
    }
}
