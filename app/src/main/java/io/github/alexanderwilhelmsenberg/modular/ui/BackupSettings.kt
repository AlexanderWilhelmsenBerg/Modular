package io.github.alexanderwilhelmsenberg.modular.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.alexanderwilhelmsenberg.modular.backup.BACKUP_MIME_TYPE
import io.github.alexanderwilhelmsenberg.modular.backup.BackupController
import io.github.alexanderwilhelmsenberg.modular.backup.backupFileName
import io.github.alexanderwilhelmsenberg.modular.organization.FolderDefinition
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspaceWidget
import java.text.DateFormat
import java.util.Date

@Composable
internal fun BackupSettings(
    controller: BackupController,
    widgets: List<WorkspaceWidget>,
    folders: List<FolderDefinition>,
    onReconnectWidget: (WorkspaceWidget) -> Unit,
    onOpenFolders: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE)) {
        it?.let(controller::export)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(controller::open)
    }
    var confirm by rememberSaveable { mutableStateOf("") }
    val pendingWidgets = widgets.filter { it.restoreProfileSerial != null }
    val pendingFolders = folders.filter { it.rulesNeedReconnect }
    Column(Modifier.fillMaxWidth()) {
        if (state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp))
        }
        state.message?.let {
            Text(it, Modifier.padding(horizontal = 24.dp, vertical = 8.dp).testTag("backup-message"))
        }
        when {
            state.needsRecovery -> SettingsRow("Finish interrupted restore", "Apply the saved launcher setup",
                SettingsIcon.UPDATES, onClick = if (state.busy) null else controller::retryRecovery)
            state.preview != null -> {
                val preview = checkNotNull(state.preview)
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Restore preview", style = MaterialTheme.typography.titleLarge)
                    Text(DateFormat.getDateTimeInstance().format(Date(preview.createdAtEpochMillis)))
                    Text("${preview.workspacePageCount} Home screens · ${preview.categoryCount} categories · ${preview.folderCount} folders")
                    if (preview.widgetRebindCount > 0) Text("${preview.widgetRebindCount} widgets to reconnect")
                    if (preview.moduleReconnectCount > 0) Text("${preview.moduleReconnectCount} add-on pages to review")
                    if (preview.unavailableApps.isNotEmpty()) Text("${preview.unavailableApps.size} apps unavailable in the selected profiles")
                    preview.unavailableModules.forEach { Text("${it.name} · Install or reconnect the add-on") }
                    if (preview.foldersNeedingRules.isNotEmpty()) Text("${preview.foldersNeedingRules.size} folders need private rules set up again")
                    for ((index, profile) in preview.unmappedProfiles.withIndex()) {
                        Text("Backup profile ${profile.id} · Choose a matching Android profile")
                        state.otherProfiles.forEachIndexed { position, serial ->
                            if (serial !in state.mappings.values) TextButton(
                                onClick = { controller.mapProfile(profile.id, serial) }, enabled = !state.busy,
                            ) { Text("Map to device profile ${position + 1}") }
                        }
                        if (index == 0) Text("Unmapped profiles stay available under Finish setup.")
                    }
                    for ((id, serial) in state.mappings) {
                        val position = state.otherProfiles.indexOf(serial)
                        if (position >= 0) TextButton(onClick = { controller.mapProfile(id, null) }, enabled = !state.busy) {
                            Text("Remove mapping for device profile ${position + 1}")
                        }
                    }
                    TextButton(onClick = { confirm = "restore" }, enabled = !state.busy,
                        modifier = Modifier.testTag("backup-confirm-preview")) { Text("Replace launcher setup") }
                    TextButton(onClick = controller::closePreview, enabled = !state.busy) { Text("Cancel") }
                }
            }
            else -> {
                SettingsRow("Save to Downloads", "Save your launcher layout as a backup file", SettingsIcon.UPDATES,
                    Modifier.testTag("backup-create"), onClick = if (state.busy) null else controller::exportToDownloads)
                SettingsRow("Choose backup location", "Save the backup to another folder", SettingsIcon.FOLDER,
                    Modifier.testTag("backup-choose-location"), onClick = if (state.busy) null else ({
                        create.launch(backupFileName())
                    }))
                SettingsRow("Restore backup", "Review a saved launcher setup", SettingsIcon.UPDATES,
                    Modifier.testTag("backup-open"), onClick = if (state.busy) null else ({
                        open.launch(arrayOf(BACKUP_MIME_TYPE, "text/plain", "application/octet-stream"))
                    }))
                if (state.hasUndo) {
                    SettingsRow("Undo restore", "Return to the setup before your last restore", SettingsIcon.HOME,
                        Modifier.testTag("backup-undo"), onClick = if (state.busy) null else ({ confirm = "undo" }))
                    SettingsRow("Clear rollback copy", "Free space used by the previous setup", SettingsIcon.ADVANCED,
                        onClick = if (state.busy) null else ({ confirm = "clear" }))
                }
                if (pendingWidgets.isNotEmpty() || pendingFolders.isNotEmpty() || state.hasUnmapped) {
                    SettingsSectionLabel("Finish setup")
                    pendingWidgets.forEach { widget ->
                        val available = (widget.restoreProfileSerial ?: -1L) >= 0L
                        SettingsRow("Reconnect widget", widget.provider.substringBefore('/'), SettingsIcon.HOME,
                            onClick = if (state.busy || !available) null else ({ onReconnectWidget(widget) }))
                    }
                    if (pendingFolders.isNotEmpty()) SettingsRow("Reconnect folder rules",
                        "${pendingFolders.size} folders · Edit rules in Folders", SettingsIcon.FOLDER,
                        onClick = if (state.busy) null else onOpenFolders)
                    if (state.hasUnmapped) SettingsRow("Review skipped profiles", "Map another profile and review the original backup",
                        SettingsIcon.APPS, onClick = if (state.busy) null else controller::reviewUnmapped)
                }
            }
        }
    }
    if (confirm.isNotEmpty()) {
        val (title, detail) = when (confirm) {
            "restore" -> "Replace launcher setup?" to "Modular will apply this layout and save your current setup for undo."
            "undo" -> "Undo restore?" to "Modular will replace the current setup with the rollback copy."
            else -> "Clear rollback copy?" to "The previous setup will be removed from Modular’s private storage."
        }
        AlertDialog(onDismissRequest = { confirm = "" }, title = { Text(title) }, text = { Text(detail) },
            confirmButton = { TextButton(onClick = {
                val action = confirm
                confirm = ""
                when (action) {
                    "restore" -> controller.restore()
                    "undo" -> controller.undoRestore()
                    else -> controller.discardUndo()
                }
            }, modifier = Modifier.testTag("backup-confirm-action")) { Text(title.removeSuffix("?")) } },
            dismissButton = { TextButton(onClick = { confirm = "" }) { Text("Cancel") } })
    }
}
