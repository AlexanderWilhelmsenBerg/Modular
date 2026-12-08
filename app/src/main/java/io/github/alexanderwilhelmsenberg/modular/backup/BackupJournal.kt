package io.github.alexanderwilhelmsenberg.modular.backup

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Serializes restore with normal writes to the launcher settings it replaces. */
internal object BackupWriteGate {
    private val mutex = Mutex()
    @Volatile var recoveryRequired = false
    @Volatile var retainedRuleIds: Set<String> = emptySet()
        private set
    @Volatile var retainedWidgetIds: Set<Int> = emptySet()
        private set

    suspend fun <T> userWrite(block: suspend () -> T): T = mutex.withLock {
        check(!recoveryRequired) { "Finish recovering the launcher setup first" }
        block()
    }

    suspend fun <T> transaction(block: suspend () -> T): T = mutex.withLock { block() }

    fun retain(state: LocalBackupState?) {
        retainedRuleIds = state?.ruleIds.orEmpty().toSet()
        retainedWidgetIds = state?.widgetIds.orEmpty().toSet()
    }
}

@Serializable
internal data class BackupOrganizationRecords(val organization: String?, val mostUsed: String?)

@Serializable
internal data class UnmappedBackup(val file: PortableBackup, val mappings: Map<String, Long>)

@Serializable
internal data class LocalBackupState(
    val organization: BackupOrganizationRecords,
    val customization: String?,
    val appearance: BackupAppearance,
    val ruleIds: List<String> = emptyList(),
    val widgetIds: List<Int> = emptyList(),
    val unmapped: UnmappedBackup? = null,
)

/** A pending target is replayed before the launcher loads settings after process death. */
@Serializable
internal data class BackupJournalRecord(
    val pending: LocalBackupState? = null,
    val undo: LocalBackupState? = null,
    val unmapped: UnmappedBackup? = null,
)

internal class BackupJournal(target: File) {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "launcher-restore-v1.json"))

    private val file = AtomicFile(target)

    fun read(): BackupJournalRecord = try {
        Json.decodeFromString<BackupJournalRecord>(file.readFully().decodeToString())
    } catch (_: FileNotFoundException) {
        BackupJournalRecord()
    }

    fun write(record: BackupJournalRecord) {
        val data = Json.encodeToString(record).encodeToByteArray()
        val output = file.startWrite()
        try {
            output.write(data)
            file.finishWrite(output)
        } catch (failure: Exception) {
            file.failWrite(output)
            throw failure
        }
    }
}
