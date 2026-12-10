package io.github.alexanderwilhelmsenberg.modular.updates

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCatalogTest {
    @Test fun selectsAnIndependentUpdateForEachChannelAndInstalledPackage() {
        val debugFiles = entry(UpdateProduct.FILES, UpdateChannel.DEBUG, 12)
        val releaseFiles = entry(UpdateProduct.FILES, UpdateChannel.RELEASE, 19)
        val releaseCore = entry(UpdateProduct.CORE, UpdateChannel.RELEASE, 5)
        val catalog = readUpdateManifest(manifest(debugFiles, releaseFiles, releaseCore))
        val installedDebug = listOf(
            InstalledUpdateProduct(UpdateProduct.CORE, 4, "0.1.3-debug", UpdateChannel.DEBUG.signer),
            InstalledUpdateProduct(UpdateProduct.FILES, 11, "0.1.10-debug", UpdateChannel.DEBUG.signer),
        )
        val debugRows = availableUpdates(installedDebug, UpdateChannel.DEBUG, catalog)
        assertEquals(listOf(null, debugFiles), debugRows.map { it.available })
        assertEquals(1, UpdateState(rows = debugRows).updateCount)
        assertTrue(updateDownloadUrl(UpdateProduct.FILES, UpdateChannel.DEBUG, debugFiles).endsWith("/addon-files-debug.apk"))
        val releaseRows = availableUpdates(
            listOf(InstalledUpdateProduct(UpdateProduct.FILES, 14, "0.1.14", UpdateChannel.RELEASE.signer)),
            UpdateChannel.RELEASE, catalog,
        )
        assertEquals(releaseFiles, releaseRows.single().available)
    }

    @Test fun equalOrOlderVersionAndForeignSignaturesAreNeverInstallable() {
        val channel = UpdateChannel.DEBUG
        val update = entry(UpdateProduct.CORE, channel, 4)
        val catalog = readUpdateManifest(manifest(update))
        val installed = InstalledUpdateProduct(UpdateProduct.CORE, 4, "0.1.3-debug", channel.signer)
        assertNull(availableUpdates(listOf(installed), channel, catalog).single().available)
        assertNull(availableUpdates(listOf(installed.copy(versionCode = 5)), channel, catalog).single().available)
        val foreign = availableUpdates(listOf(installed.copy(versionCode = 3, signer = "local")), channel, catalog).single()
        assertFalse(foreign.compatible)
        assertNull(foreign.available)
        assertNotNull(availableUpdates(listOf(installed.copy(versionCode = 3)), channel, catalog).single().available)
    }

    @Test fun rejectsDuplicatePackagesAndUnsafePaths() {
        val valid = entry(UpdateProduct.CORE, UpdateChannel.RELEASE, 4)
        assertTrue(runCatching { readUpdateManifest(manifest(valid, valid)) }.isFailure)
        assertTrue(runCatching { readUpdateManifest(manifest(valid.copy(tag = "../../elsewhere"))) }.isFailure)
        assertTrue(runCatching { readUpdateManifest(manifest(valid.copy(packageName = "other.app"))) }.isFailure)
        assertTrue(runCatching { readUpdateManifest(manifest(valid.copy(size = MAX_APK_BYTES + 1))) }.isFailure)
        assertTrue(runCatching { updateDownloadUrl(UpdateProduct.CORE, UpdateChannel.DEBUG, valid) }.isFailure)
    }

    @Test fun newerCatalogAddsFeatureProvidersWithoutChangingLegacyPackageRules() {
        val calendar = entry(UpdateProduct.CALENDAR, UpdateChannel.DEBUG, 1)
        val core = entry(UpdateProduct.CORE, UpdateChannel.RELEASE, 8)
        assertTrue(runCatching { readUpdateManifest(manifest(calendar)) }.isFailure)
        assertEquals(mapOf(core.packageName to core), readUpdateManifest(manifest(core)))
        assertEquals(mapOf(core.packageName to core, calendar.packageName to calendar),
            readUpdateManifest(manifest(core, calendar, version = 2)))
    }

    private fun entry(product: UpdateProduct, channel: UpdateChannel, version: Long) = PublishedUpdate(
        product.packageName(channel), version, "version-$version", "modular-updates-123-1", 1024, "a".repeat(64),
    )

    private fun manifest(vararg entries: PublishedUpdate, version: Int = 1) = buildJsonObject {
        put("schemaVersion", version)
        put("packages", buildJsonArray {
            entries.forEach { add(Json.encodeToJsonElement(PublishedUpdate.serializer(), it)) }
        })
    }.toString()
}
