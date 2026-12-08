package io.github.alexanderwilhelmsenberg.modular.backup

import android.appwidget.AppWidgetManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.os.UserManager
import android.provider.MediaStore
import android.util.Log
import io.github.alexanderwilhelmsenberg.modular.appearance.AppearanceSettingsStore
import io.github.alexanderwilhelmsenberg.modular.apps.AppCatalog
import io.github.alexanderwilhelmsenberg.modular.apps.AppCustomizationStore
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationStore
import io.github.alexanderwilhelmsenberg.modular.widgets.WidgetStageJournal
import io.github.alexanderwilhelmsenberg.modular.widgets.workspaceHostToken
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val BACKUP_MIME_TYPE = "application/json"
internal fun backupFileName() = "Modular-backup-${LocalDate.now()}.json"

internal data class BackupUiState(
    val busy: Boolean = false,
    val message: String? = null,
    val needsRecovery: Boolean = false,
    val preview: BackupRestorePreview? = null,
    val hasUndo: Boolean = false,
    val hasUnmapped: Boolean = false,
    val mappings: Map<String, Long> = emptyMap(),
    val otherProfiles: List<Long> = emptyList(),
)

internal class BackupController(
    context: Context,
    private val scope: CoroutineScope,
    private val organization: OrganizationStore,
    private val appCustomizations: AppCustomizationStore,
    private val appearance: AppearanceSettingsStore,
    private val catalog: () -> AppCatalog,
    private val providers: () -> Set<BackupProviderIdentity>,
    private val journal: BackupJournal = BackupJournal(context.applicationContext),
) {
    private val context = context.applicationContext
    private val users = this.context.getSystemService(UserManager::class.java)
    private val primarySerial get() = users.getSerialNumberForUser(Process.myUserHandle())
    private val mutableState = MutableStateFlow(BackupUiState())
    val state = mutableState.asStateFlow()
    private var candidate: PortableBackup? = null

    suspend fun initialize() {
        withContext(Dispatchers.IO + NonCancellable) {
            BackupWriteGate.transaction {
                try {
                    val record = journal.read()
                    BackupWriteGate.retain(record.undo ?: record.pending)
                    if (record.pending != null) finishPending(record)
                    else publish(record)
                } catch (_: Exception) {
                    recoveryFailed()
                }
            }
        }
    }

    fun retryRecovery() = launch("Could not recover the launcher setup.") { initialize() }

    fun export(uri: Uri) = saveBackup("Could not write the backup to the selected location.") { bytes ->
        writeBackup(uri, bytes)
        "Backup saved."
    }

    fun exportToDownloads() = saveBackup("Could not write the backup to Downloads. Try Choose backup location.") { bytes ->
        val resolver = context.contentResolver
        val name = backupFileName()
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, BACKUP_MIME_TYPE)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        var published = false
        try {
            writeBackup(uri, bytes)
            val displayName = runCatching {
                resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            }.getOrNull()
            val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            check(resolver.update(uri, ready, null, null) == 1)
            published = true
            if (displayName == null) "Backup saved to Downloads." else "Saved $displayName to Downloads."
        } finally {
            if (!published) runCatching { resolver.delete(uri, null, null) }
        }
    }

    private fun saveBackup(destinationError: String, write: (ByteArray) -> String) = launch(
        "Could not prepare a backup of the current launcher setup."
    ) {
        val bytes = BackupWriteGate.userWrite {
            val (layout, mostUsed) = organization.readBackupOrganization()
            val customization = appCustomizations.decodeBackupCustomization(appCustomizations.readBackupCustomization())
            val hostToken = workspaceHostToken(context)
            val manager = AppWidgetManager.getInstance(context)
            val file = captureBackupLayout(layout, mostUsed, customization, appearance.readBackupAppearance(),
                primarySerial, System.currentTimeMillis()) { widget ->
                widget.restoreProfileSerial ?: widget.takeIf { it.hostToken == hostToken }?.let {
                    runCatching { manager.getAppWidgetInfo(it.appWidgetId)?.profile }
                        .getOrNull()?.let(users::getSerialNumberForUser)
                }
            }
            PortableBackupCodec.encode(file)
        }
        val message = try {
            write(bytes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w("LauncherBackup", "Export write failed (${failure.javaClass.simpleName})")
            destinationError
        }
        mutableState.update { it.copy(message = message) }
    }

    private fun writeBackup(uri: Uri, bytes: ByteArray) {
        checkNotNull(context.contentResolver.openOutputStream(uri, "w")).use { it.write(bytes) }
    }

    fun open(uri: Uri) = launch("Could not open this backup. Check that it is a valid Modular backup.") {
        val backup = checkNotNull(context.contentResolver.openInputStream(uri)).use(PortableBackupCodec::read)
        showPreview(backup, emptyMap())
    }

    fun reviewUnmapped() = launch("Could not open the saved profile review.") {
        journal.read().unmapped?.let { showPreview(it.file, it.mappings) }
    }

    fun mapProfile(id: String, serial: Long?) = launch("Could not map that profile.") {
        val backup = candidate ?: return@launch
        val current = state.value
        require(backup.profiles.any { !it.primary && it.id == id })
        require(serial == null || serial in current.otherProfiles)
        val mapping = current.mappings.filter { (key, value) -> key != id && value != serial }.toMutableMap()
        if (serial != null) mapping[id] = serial
        showPreview(backup, mapping)
    }

    fun closePreview() {
        if (state.value.busy) return
        candidate = null
        mutableState.update { it.copy(preview = null, mappings = emptyMap(), message = null) }
    }

    fun restore() = launch("Could not restore this backup. Check the layout and try again.") {
        val backup = candidate ?: return@launch
        val previousMappings = state.value.mappings
        val mappings = currentMappings(backup, previousMappings)
        if (mappings != previousMappings) {
            showPreview(backup, mappings)
            mutableState.update { it.copy(message = "Available profiles changed. Review the updated mapping.") }
            return@launch
        }
        val restored = restoreBackupLayout(backup, mappings)
        val records = organization.prepareBackupRecords(restored.organization, backup.mostUsed.enabled,
            backup.mostUsed.days, backup.mostUsed.suggestedCount)
        val unmapped = if (backup.profiles.any { it.id !in mappings }) UnmappedBackup(backup, mappings) else null
        val newState = LocalBackupState(records, appCustomizations.encodeBackupCustomization(restored.customizations),
            backup.appearance, unmapped = unmapped)
        withContext(NonCancellable) {
            BackupWriteGate.transaction {
                check(!BackupWriteGate.recoveryRequired)
                check(WidgetStageJournal(context).read() == null) { "Finish the open widget setup first" }
                val previous = journal.read()
                val (current, _) = organization.readBackupOrganization()
                val hostToken = workspaceHostToken(context)
                val originalPresentation = appCustomizations.readBackupCustomization()
                appCustomizations.decodeBackupCustomization(originalPresentation)
                val undo = LocalBackupState(
                    organization.readBackupRecords(), originalPresentation,
                    appearance.readBackupAppearance(),
                    current.folders.flatMap { it.conditionIds },
                    current.widgets.filter { it.hostToken == hostToken }.map { it.appWidgetId },
                    previous.unmapped,
                )
                begin(BackupJournalRecord(pending = newState, undo = undo))
            }
        }
        candidate = null
        mutableState.update { it.copy(preview = null, message = "Launcher setup restored.") }
    }

    fun undoRestore() = launch("Could not undo the restore.") {
        withContext(NonCancellable) {
            BackupWriteGate.transaction {
                check(!BackupWriteGate.recoveryRequired)
                check(WidgetStageJournal(context).read() == null) { "Finish the open widget setup first" }
                val undo = journal.read().undo ?: return@transaction
                begin(BackupJournalRecord(pending = undo, undo = null))
            }
        }
        mutableState.update { it.copy(preview = null, message = "Previous launcher setup restored.") }
    }

    fun discardUndo() = launch("Could not clear the rollback copy.") {
        BackupWriteGate.userWrite {
            val record = journal.read().copy(undo = null)
            journal.write(record)
            publish(record)
        }
        mutableState.update { it.copy(message = "Rollback copy cleared.") }
    }

    private suspend fun begin(record: BackupJournalRecord) {
        journal.write(record)
        BackupWriteGate.retain(record.undo ?: record.pending)
        BackupWriteGate.recoveryRequired = true
        try {
            finishPending(record)
        } catch (failure: Exception) {
            recoveryFailed()
            throw failure
        }
    }

    private suspend fun finishPending(record: BackupJournalRecord) {
        val target = checkNotNull(record.pending)
        organization.replaceBackupRecords(target.organization)
        appCustomizations.replaceBackupCustomization(target.customization)
        appearance.replaceBackupAppearance(target.appearance)
        val complete = record.copy(pending = null, unmapped = target.unmapped)
        journal.write(complete)
        publish(complete)
    }

    private fun publish(record: BackupJournalRecord) {
        BackupWriteGate.recoveryRequired = false
        BackupWriteGate.retain(record.undo)
        mutableState.update {
            it.copy(needsRecovery = false, hasUndo = record.undo != null, hasUnmapped = record.unmapped != null)
        }
    }

    private fun recoveryFailed() {
        BackupWriteGate.recoveryRequired = true
        mutableState.update {
            it.copy(needsRecovery = true, message = "The restore was interrupted. Retry to finish applying it.")
        }
    }

    private fun showPreview(backup: PortableBackup, chosen: Map<String, Long>) {
        val mappings = currentMappings(backup, chosen)
        val reverse = mappings.entries.associate { it.value to it.key }
        val apps = catalog().apps.mapNotNull { installed ->
            reverse[installed.key.profileSerial]?.let {
                BackupApp(BackupComponent(installed.key.packageName, installed.key.activityName), it)
            }
        }.toSet()
        candidate = backup
        mutableState.update {
            it.copy(preview = previewBackupRestore(backup, BackupDestination(mappings.keys, apps, providers())),
                mappings = mappings, otherProfiles = otherProfiles(), message = null)
        }
    }

    private fun currentMappings(backup: PortableBackup, chosen: Map<String, Long>): Map<String, Long> {
        val secondary = otherProfiles().toSet()
        return chosen.filterValues { it in secondary } + (backup.profiles.single { it.primary }.id to primarySerial)
    }

    private fun otherProfiles(): List<Long> =
        context.getSystemService(LauncherApps::class.java).profiles.map(users::getSerialNumberForUser)
            .filter { it >= 0 && it != primarySerial }.distinct().sorted()

    private fun launch(error: String, action: suspend () -> Unit) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, message = null) }
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val message = if (failure.message == "Finish the open widget setup first") failure.message else error
                mutableState.update { it.copy(message = if (it.needsRecovery) it.message else message) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }
}
