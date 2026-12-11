package io.github.alexanderwilhelmsenberg.modular.backup

import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class PortableBackupTest {
    private val phone = BackupProfile("p0", primary = true)
    private val work = BackupProfile("p1")
    private val calculator = BackupApp(BackupComponent("example.calc", "example.calc.Calculator"), phone.id)
    private val workCalculator = calculator.copy(profileId = work.id)
    private val provider = BackupComponent("example.media", "example.media.AddOn")
    private val module = BackupModulePage(
        id = "dashboard", name = "Music", component = provider, providerId = "example.media",
        signingDigests = listOf("a".repeat(64)),
    )
    private val folder = BackupFolder(
        id = "listening", name = "Listening", apps = listOf(calculator, workCalculator),
        visibility = BackupFolderVisibility.SMART, needsRules = true,
    )
    private val layout = PortableBackup(
        createdAtEpochMillis = 1_797_000_000_000,
        profiles = listOf(phone, work),
        pageOrder = listOf(BackupPage.Widget("widgets"), BackupPage.Home,
            BackupPage.Category("work"), BackupPage.Module(module.id)),
        categories = listOf(BackupCategory("work", "Work", enabled = true, showInAllApps = false)),
        memberships = listOf(BackupMembership("work", workCalculator, include = true)),
        folders = listOf(folder),
        mostUsed = BackupMostUsed(enabled = true, pins = listOf(BackupPin.App(calculator), BackupPin.Folder(folder.id))),
        appPresentation = listOf(BackupAppPresentation(workCalculator, alias = "Work calculator", hidden = true)),
        home = BackupHome(listeningEnabled = true, listeningApps = listOf(calculator)),
        widgetPages = listOf(BackupNamedPage("widgets", "Widgets")),
        modulePages = listOf(module),
        widgets = listOf(BackupWidget(BackupPage.Widget("widgets"), provider, phone.id, heightDp = 180)),
        appearance = BackupAppearance(theme = BackupTheme.AMOLED),
    )

    @Test fun roundTripUsesPortableRecordsOnly() {
        val bytes = PortableBackupCodec.encode(layout)
        assertEquals(layout, PortableBackupCodec.read(ByteArrayInputStream(bytes)))
        val text = bytes.decodeToString()
        for (privateField in listOf("profileSerial", "appWidgetId", "hostToken", "conditionIds",
            "configurationJson", "ssid", "latitude", "token", "grantedCapabilities", "usageHistory")) {
            assertFalse("Private field included: $privateField", text.contains("\"$privateField\""))
        }
    }

    @Test fun minimalVersionOneFileReadsWithDefaults() {
        val json = """{"format":"modular-launcher-backup","version":1,"createdAtEpochMillis":1,
            "profiles":[{"id":"p0","primary":true}],"pageOrder":[{"type":"home"}]}"""
        val backup = PortableBackupCodec.decode(json.encodeToByteArray())
        assertEquals(BackupHome(), backup.home)
        assertEquals(BackupAppearance(), backup.appearance)
        assertEquals(emptyList<BackupWidget>(), backup.widgets)
    }

    @Test fun homeRailAndPaddingSurviveBackupRestore() {
        val home = layout.home.copy(showHomeAlphabet = false, homeHorizontalPaddingDp = 16, homeVerticalPaddingDp = 28)
        val configured = layout.copy(home = home)
        val restored = restoreBackupLayout(PortableBackupCodec.decode(PortableBackupCodec.encode(configured)),
            mapOf(phone.id to 10L)).organization.workspacePreferences
        assertFalse(restored.showHomeAlphabet)
        assertEquals(16, restored.homeHorizontalPaddingDp)
        assertEquals(28, restored.homeVerticalPaddingDp)
        assertThrows(IllegalArgumentException::class.java) { PortableBackupCodec.encode(configured.copy(version = 3)) }
    }

    @Test fun widgetStackKeepsItsSelectedPlaceholderWhenRestored() {
        val first = layout.widgets.single().copy(placementId = "first")
        val second = first.copy(provider = BackupComponent("example.other", "example.other.Widget"),
            profileId = work.id, placementId = "second")
        val stack = BackupWidgetSlot("stack", "first", listOf("first", "second"), "second")
        val data = layout.copy(widgets = listOf(first, second), widgetSlots = listOf(stack))
        val restored = restoreBackupLayout(PortableBackupCodec.decode(PortableBackupCodec.encode(data)),
            mapOf(phone.id to 10L)).organization
        assertEquals(listOf(-1, -2), restored.widgets.map { it.appWidgetId })
        assertEquals(-1L, restored.widgets.last().restoreProfileSerial)
        assertEquals("second", restored.widgetSlots.single().selected)
        assertEquals(listOf("first", "second"), restored.widgetSlots.single().members)
        assertThrows(IllegalArgumentException::class.java) {
            PortableBackupCodec.encode(data.copy(widgetSlots = listOf(stack.copy(selected = "missing"))))
        }
    }

    @Test fun portablePopupsAndQuickActionUseProfileReferences() {
        val shortcut = BackupPopupItem.Shortcut(workCalculator, "share-document", "Share document")
        val popup = BackupPopup(BackupPopupOwner.App(calculator), listOf(shortcut))
        val file = layout.copy(popups = listOf(popup), quickAction = BackupQuickAction.Item(shortcut))
        val encoded = PortableBackupCodec.encode(file)
        assertEquals(file, PortableBackupCodec.decode(encoded))
        assertFalse(encoded.decodeToString().contains("profileSerial"))
        assertThrows(IllegalArgumentException::class.java) { PortableBackupCodec.encode(file.copy(version = 1)) }
    }

    @Test fun legacyAddonPlacementKeepsItsLongComponentId() {
        val namespace = "io.github.alexanderwilhelmsenberg.modular.addon.homeassistant"
        val component = BackupComponent("$namespace.debug", "$namespace.DashboardService")
        val legacy = module.copy(component = component, id = component.flattened())
        val source = layout.copy(modulePages = listOf(legacy),
            pageOrder = layout.pageOrder.dropLast(1) + BackupPage.Module(legacy.id))
        assertEquals(source, PortableBackupCodec.decode(PortableBackupCodec.encode(source)))
        val unrelatedId = "x".repeat(129)
        assertThrows(IllegalArgumentException::class.java) {
            PortableBackupCodec.encode(source.copy(modulePages = listOf(legacy.copy(id = unrelatedId)),
                pageOrder = source.pageOrder.dropLast(1) + BackupPage.Module(unrelatedId)))
        }
    }

    @Test fun invalidOrUnrecognizedDocumentsAreRejected() {
        val previouslyValid = PortableBackupCodec.encode(layout).decodeToString()
        val invalid = listOf(
            byteArrayOf(0x80.toByte()),
            "{".encodeToByteArray(),
            previouslyValid.replace("\"version\":$BACKUP_VERSION", "\"version\":99").encodeToByteArray(),
            previouslyValid.replace("\"version\":$BACKUP_VERSION,", "").encodeToByteArray(),
            previouslyValid.replaceFirst("{", "{\"password\":\"fixture\",").encodeToByteArray(),
            ("[".repeat(33) + "]".repeat(33)).encodeToByteArray(),
        )
        invalid.forEach { bytes ->
            assertThrows(IllegalArgumentException::class.java) { PortableBackupCodec.decode(bytes) }
        }
    }

    @Test fun rejectsBrokenReferencesAndLayoutConstraints() {
        val invalid = listOf(
            layout.copy(pageOrder = layout.pageOrder + BackupPage.Home),
            layout.copy(profiles = listOf(phone)),
            layout.copy(folders = listOf(folder.copy(apps = listOf(calculator, calculator)))),
            layout.copy(memberships = layout.memberships + layout.memberships.single()),
            layout.copy(widgets = listOf(layout.widgets.single().copy(page = BackupPage.Module(module.id)))),
            layout.copy(modulePages = listOf(module.copy(signingDigests = listOf("invalid")))),
            layout.copy(home = layout.home.copy(gridColumnCount = -1)),
        )
        invalid.forEach { backup ->
            assertThrows(IllegalArgumentException::class.java) { PortableBackupCodec.encode(backup) }
        }
    }

    @Test fun inputLimitDoesNotDependOnFileMetadata() {
        val stream = object : InputStream() {
            override fun read() = 32
            override fun read(buffer: ByteArray): Int {
                buffer.fill(32)
                return buffer.size
            }
        }
        val error = assertThrows(IllegalArgumentException::class.java) { PortableBackupCodec.read(stream) }
        assertEquals("Backup is too large", error.message)
    }

    @Test fun previewUsesExactProfileAndSigningIdentityAndListsReconnection() {
        val decoded = PortableBackupCodec.decode(PortableBackupCodec.encode(layout))
        val destination = BackupDestination(
            mappedProfileIds = setOf(phone.id),
            apps = setOf(calculator, workCalculator),
            providers = setOf(BackupProviderIdentity(provider, module.providerId, setOf("b".repeat(64)))),
        )
        val preview = previewBackupRestore(decoded, destination)
        assertEquals(3, preview.workspacePageCount)
        assertEquals(1, preview.categoryCount)
        assertEquals(1, preview.folderCount)
        assertEquals(1, preview.widgetRebindCount)
        assertEquals(1, preview.moduleReconnectCount)
        assertEquals(listOf(work), preview.unmappedProfiles)
        assertEquals(listOf(workCalculator), preview.unavailableApps)
        assertEquals(listOf(module), preview.unavailableModules)
        assertEquals(listOf(folder), preview.foldersNeedingRules)
        val installed = destination.copy(mappedProfileIds = setOf(phone.id, work.id),
            providers = setOf(BackupProviderIdentity(provider, module.providerId, module.signingDigests.toSet())))
        val reconnected = previewBackupRestore(decoded, installed)
        assertEquals(emptyList<BackupApp>(), reconnected.unavailableApps)
        assertEquals(emptyList<BackupModulePage>(), reconnected.unavailableModules)
    }

    @Test fun manuallyHiddenFolderRetainsItsRuleReconnectMarker() {
        val hidden = folder.copy(visibility = BackupFolderVisibility.HIDDEN)
        val decoded = PortableBackupCodec.decode(PortableBackupCodec.encode(layout.copy(folders = listOf(hidden))))
        assertEquals(listOf(hidden), previewBackupRestore(decoded, BackupDestination()).foldersNeedingRules)
    }
}
