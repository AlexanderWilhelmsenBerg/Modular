package io.github.alexanderwilhelmsenberg.modular.backup

import android.content.ContentValues
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import io.github.alexanderwilhelmsenberg.modular.appearance.AppearanceSettingsStore
import io.github.alexanderwilhelmsenberg.modular.apps.AppCatalog
import io.github.alexanderwilhelmsenberg.modular.apps.AppCustomizationStore
import io.github.alexanderwilhelmsenberg.modular.organization.FolderDefinition
import io.github.alexanderwilhelmsenberg.modular.organization.FolderVisibilityMode
import io.github.alexanderwilhelmsenberg.modular.organization.ModuleHomePage
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationBatch
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationEdit
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationStore
import io.github.alexanderwilhelmsenberg.modular.ui.WorkspaceFixtureProvider
import io.github.alexanderwilhelmsenberg.modular.widgets.WorkspaceWidgetController
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspaceWidget
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRestoreIntegrationTest {
    @Test fun exportPreviewRestoreUndoAndRecoverInterruptedCommit() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val id = UUID.randomUUID().toString()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val files = File(context.cacheDir, "backup-$id").apply { mkdirs() }
        fun preferences(name: String) = PreferenceDataStoreFactory.create(scope = scope) {
            File(files, "$name.preferences_pb")
        }
        val organization = OrganizationStore(preferences("organization"))
        val customizations = AppCustomizationStore(preferences("apps"))
        val appearance = AppearanceSettingsStore(preferences("appearance"))
        val journal = BackupJournal(File(files, "restore.json"))
        fun controller() = BackupController(context, scope, organization, customizations, appearance,
            catalog = { AppCatalog() }, providers = { emptySet() }, journal = journal)
        val backup = controller()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val provider = ComponentName(instrumentation.context, WorkspaceFixtureProvider::class.java)
        val widgetController = withContext(Dispatchers.Main) {
            WorkspaceWidgetController(context, organization, CoroutineScope(scope.coroutineContext + Dispatchers.Main))
        }
        val resolver = context.contentResolver
        val downloads = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        fun publishedBackups(): Set<Long> = checkNotNull(resolver.query(downloads,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0",
            arrayOf("Modular-backup-%"), null)).use { rows ->
            buildSet { while (rows.moveToNext()) add(rows.getLong(0)) }
        }
        val legacyPackage = "io.github.alexanderwilhelmsenberg.modular.addon.homeassistant"
        val legacyComponent = "${legacyPackage}.debug/$legacyPackage.DashboardService"
        val legacyPage = ModuleHomePage(legacyComponent, "modular.home-assistant", "Home Assistant")
        val document = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "picker-backup-test-$id.json")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
        }))
        val earlierBackups = publishedBackups()
        try {
            backup.initialize()
            appearance.replaceBackupAppearance(BackupAppearance(BackupTheme.AMOLED))
            val widget = WorkspaceWidget(42, "home", provider.flattenToString(),
                heightDp = 288, columnSpan = 2, rowSpan = 3, gridColumn = 1, gridRow = 2)
            organization.update(OrganizationBatch(listOf(
                OrganizationEdit.CreateFolder(FolderDefinition("media", "Media",
                    visibilityMode = FolderVisibilityMode.SMART, conditionIds = listOf("private-rule-reference"))),
                OrganizationEdit.SetWidgets(listOf(widget)),
                OrganizationEdit.AddModulePage(legacyPage),
            ), organization.currentSnapshot().revision)).getOrThrow()
            backup.export(document)
            backup.idle()
            assertEquals("Backup saved.", backup.state.value.message)
            val exported = checkNotNull(resolver.openInputStream(document)).use(PortableBackupCodec::read)
            assertTrue(exported.folders.single().needsRules)
            assertEquals(288, exported.widgets.single().heightDp)
            assertEquals(legacyComponent, exported.modulePages.single().id)

            backup.exportToDownloads()
            backup.idle()
            assertTrue(backup.state.value.message.orEmpty().endsWith("to Downloads."))
            val downloaded = ContentUris.withAppendedId(downloads, (publishedBackups() - earlierBackups).single())
            val direct = checkNotNull(resolver.openInputStream(downloaded)).use(PortableBackupCodec::read)
            assertEquals(exported.copy(createdAtEpochMillis = direct.createdAtEpochMillis), direct)

            val oldLayout = organization.currentSnapshot()
            organization.update(OrganizationBatch(listOf(OrganizationEdit.DeleteFolder("media"),
                OrganizationEdit.SetWidgets(emptyList()), OrganizationEdit.RemoveModulePage(legacyComponent)),
                oldLayout.revision)).getOrThrow()
            appearance.replaceBackupAppearance(BackupAppearance(BackupTheme.DARK))
            backup.open(downloaded)
            backup.idle()
            assertNotNull(backup.state.value.preview)
            assertTrue(organization.currentSnapshot().folders.isEmpty())
            assertTrue(organization.currentSnapshot().modulePages.isEmpty())
            backup.restore()
            backup.idle()
            val restored = organization.currentSnapshot()
            assertEquals("Launcher setup restored.", backup.state.value.message)
            assertEquals("Media", restored.folders.single().name)
            assertEquals(legacyPage, restored.modulePages.single())
            assertTrue(restored.folders.single().rulesNeedReconnect)
            assertTrue(restored.folders.single().conditionIds.isEmpty())
            val placeholder = restored.widgets.single()
            assertTrue(placeholder.appWidgetId < 0)
            assertEquals(widget.columnSpan to widget.rowSpan, placeholder.columnSpan to placeholder.rowSpan)
            assertEquals(BackupTheme.AMOLED, appearance.readBackupAppearance().theme)
            val command = instrumentation.uiAutomation.executeShellCommand("appwidget grantbind --package ${context.packageName}")
            ParcelFileDescriptor.AutoCloseInputStream(command).use { it.readBytes() }
            withContext(Dispatchers.Main) { widgetController.reconnectWidget(placeholder) }
            val reconnected = withTimeout(15_000) {
                organization.snapshots.first { snapshot -> snapshot.widgets.singleOrNull()?.appWidgetId?.let { it > 0 } == true }
                    .widgets.single()
            }
            assertEquals(placeholder.gridColumn to placeholder.gridRow, reconnected.gridColumn to reconnected.gridRow)
            assertEquals(placeholder.columnSpan to placeholder.rowSpan, reconnected.columnSpan to reconnected.rowSpan)
            assertNotNull(widgetController.providerInfo(reconnected))
            withTimeout(15_000) {
                while (io.github.alexanderwilhelmsenberg.modular.widgets.WidgetStageJournal(context).read() != null) delay(20)
            }
            widgetController.removeWidgetAndAwait(reconnected.appWidgetId).getOrThrow()
            val reopened = controller()
            reopened.initialize()
            assertTrue(reopened.state.value.hasUndo)
            reopened.undoRestore()
            reopened.idle()
            assertTrue(organization.currentSnapshot().folders.isEmpty())
            assertEquals(BackupTheme.DARK, appearance.readBackupAppearance().theme)
            assertNull(journal.read().undo)

            val recovery = LocalBackupState(organization.readBackupRecords(), null,
                BackupAppearance(BackupTheme.LIGHT))
            journal.write(BackupJournalRecord(pending = recovery))
            controller().initialize()
            assertEquals(BackupTheme.LIGHT, appearance.readBackupAppearance().theme)
            assertNull(journal.read().pending)
        } finally {
            val command = instrumentation.uiAutomation.executeShellCommand("appwidget revokebind --package ${context.packageName}")
            ParcelFileDescriptor.AutoCloseInputStream(command).use { it.readBytes() }
            resolver.delete(document, null, null)
            for (downloadId in publishedBackups() - earlierBackups) {
                resolver.delete(ContentUris.withAppendedId(downloads, downloadId), null, null)
            }
            scope.cancel()
            files.deleteRecursively()
        }
    }

    private suspend fun BackupController.idle() = withTimeout(20_000) { state.first { !it.busy } }
}
