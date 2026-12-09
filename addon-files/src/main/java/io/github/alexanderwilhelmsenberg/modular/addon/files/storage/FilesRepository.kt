package io.github.alexanderwilhelmsenberg.modular.addon.files.storage

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor

/** Blocking I/O API. Call from an I/O dispatcher, never the main thread. */
interface FilesRepository {
    /** Optional confined/granted local path for read-only metadata inspection. Never authorizes writes. */
    fun localMetadataPath(id: String): String? = null
    fun locations(): List<StorageLocation>
    /** Call after ACTION_OPEN_DOCUMENT_TREE succeeds; its returned read/write flags are persisted. */
    fun addSelectedFolder(uri: Uri, grantFlags: Int): StorageLocation
    fun removeSelectedFolder(locationId: String)
    fun list(folderId: String, offset: Int = 0, limit: Int = 100, sort: FileSort = FileSort.NAME, showHidden: Boolean = false): FilePage
    /** Display-only metadata. Never use this for collision checks, deletion, copying, or writes. */
    fun cachedListing(folderId: String, offset: Int = 0, limit: Int = 100, sort: FileSort = FileSort.NAME, showHidden: Boolean = false): FilePage? = null
    fun invalidateListing(folderId: String) {}
    fun get(id: String): FileEntry
    fun search(folderIds: List<String>, filter: SearchFilter, cancel: Cancellation = Cancellation { false }): SearchPage
    fun searchPage(folderIds: List<String>, filter: SearchFilter, offset: Int, limit: Int = 100, cancel: Cancellation = Cancellation { false }): SearchPage
    /** Bound launcher queries to immediate children of available Downloads folders. */
    fun searchDownloads(query: String, cancel: Cancellation): List<FileEntry> = emptyList()
    fun directoryTotal(folderId: String, cancel: Cancellation = Cancellation { false }): DirectoryTotal
    fun cachedDirectoryTotal(folderId: String): DirectoryTotal?
    fun openRead(id: String): ParcelFileDescriptor
    /** Checks the expected fingerprint immediately before opening; provider atomic save varies. */
    fun openWrite(id: String, expectedFingerprint: String): ParcelFileDescriptor
    /** Direct-storage writes stage alongside the original and require an explicit commit after closing the descriptor. */
    fun beginStagedWrite(id: String, expectedFingerprint: String): StagedWrite
    fun commitStagedWrite(token: String): FileEntry
    fun cancelStagedWrite(token: String)
    fun fingerprint(id: String): String
    /** Delete/trash reviews check identity and metadata, not file-content equality. */
    fun identityFingerprint(id: String, cancel: Cancellation, progress: Progress): String =
        fingerprint(id, cancel, progress)
    fun fingerprint(id: String, cancel: Cancellation, progress: Progress): String {
        check(!cancel.isCanceled()) { "Verification canceled" }
        return fingerprint(id).also { check(!cancel.isCanceled()) { "Verification canceled" } }
    }
    fun scopedContent(id: String): ScopedContent
    fun createDirectory(parentId: String, name: String): FileEntry
    fun createFile(parentId: String, name: String, mimeType: String): FileEntry
    fun rename(id: String, newName: String): FileEntry
    fun renameReviewed(id: String, newName: String, expectedIdentity: String): FileEntry {
        check(identityFingerprint(id, Cancellation { false }, Progress { _, _, _ -> }) == expectedIdentity) { "File changed" }
        return rename(id, newName)
    }
    fun copyOrMove(ids: List<String>, destinationId: String, move: Boolean, collision: CollisionChoice, cancel: Cancellation = Cancellation { false }, progress: Progress = Progress { _, _, _ -> }, replacementPlans: Map<String, DeletionPlan> = emptyMap()): OperationResult
    fun prepareDeletion(ids: List<String>, cancel: Cancellation = Cancellation { false }): DeletionPlan
    fun prepareDeletion(ids: List<String>, cancel: Cancellation, progress: Progress): DeletionPlan = prepareDeletion(ids, cancel)
    /** Refuses incomplete or changed plans. Never falls back to permanent deletion. */
    fun moveToTrash(plan: DeletionPlan, cancel: Cancellation = Cancellation { false }, progress: Progress = Progress { _, _, _ -> }): OperationResult
    fun trashEntries(): List<TrashEntry>
    /** Display-only snapshot while a mutation owns storage; review always reads live entries. */
    fun cachedTrashEntries(): List<TrashEntry>? = null
    fun trashSummary(): TrashSummary
    fun trashReviewDiagnostics(): Map<String, Long> = emptyMap()
    fun restore(ids: List<String>, choices: Map<String, RestoreChoice>, cancel: Cancellation = Cancellation { false }): OperationResult
    fun prepareEmptyTrash(ids: List<String>): EmptyTrashPlan
    fun prepareEmptyTrash(ids: List<String>, cancel: Cancellation): EmptyTrashPlan {
        check(!cancel.isCanceled()) { "Trash review canceled" }
        return prepareEmptyTrash(ids).also { check(!cancel.isCanceled()) { "Trash review canceled" } }
    }
    fun prepareEmptyTrash(ids: List<String>, cancel: Cancellation, progress: Progress): EmptyTrashPlan = prepareEmptyTrash(ids, cancel)
    fun emptyTrash(plan: EmptyTrashPlan, cancel: Cancellation = Cancellation { false }): OperationResult
    fun emptyTrash(plan: EmptyTrashPlan, cancel: Cancellation, progress: Progress): OperationResult = emptyTrash(plan, cancel)
    fun history(): List<OperationHistoryEntry>
    fun clearHistory()
    /** Revalidates both sides; supports the latest successful rename, move, or trash action. */
    fun undoLast(): OperationResult
}

private object RepositoryHolder {
    private var instance: AndroidFilesRepository? = null
    private var application: Context? = null
    fun get(context: Context): FilesRepository = synchronized(this) {
        val app = context.applicationContext
        if (application !== app || instance == null) {
            application = app
            instance = AndroidFilesRepository(app)
        }
        requireNotNull(instance)
    }
}

fun createFilesRepository(context: Context): FilesRepository = RepositoryHolder.get(context)
