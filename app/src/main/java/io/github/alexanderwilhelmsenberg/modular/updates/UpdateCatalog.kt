package io.github.alexanderwilhelmsenberg.modular.updates

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val REPOSITORY = "https://github.com/AlexanderWilhelmsenBerg/Modular"
internal const val WIDGET_ADDON_DOWNLOADS_URL = "$REPOSITORY/releases/tag/modular-phases-3-6-preview-0.1.8"
internal const val UPDATE_MANIFEST_URL = "$REPOSITORY/releases/latest/download/updates-v2.json"
internal const val LEGACY_UPDATE_MANIFEST_URL = "$REPOSITORY/releases/latest/download/updates-v1.json"
private const val BASE_PACKAGE = "io.github.alexanderwilhelmsenberg.modular"
internal const val MAX_MANIFEST_BYTES = 64 * 1024
internal const val MAX_APK_BYTES = 256L * 1024 * 1024

internal enum class UpdateChannel(val assetSuffix: String, val packageSuffix: String, val signer: String) {
    DEBUG("debug", ".debug", "fa9ab6f9a0771e5b29feec3ced42136387995e5f31ef5d75c9a0384259096f88"),
    RELEASE("release", "", "631f4dcb3498006ae23755926ce3d4ac859fd9d1eb5806c5ca28d2de041f4280");

    companion object {
        fun forCorePackage(packageName: String) = if (packageName.endsWith(".debug")) DEBUG else RELEASE
    }
}

internal enum class UpdateProduct(
    val label: String,
    private val suffix: String,
    private val filePrefix: String,
    val catalogVersion: Int = 1,
) {
    CORE("Modular Core", "", "app"),
    FILES("Files", ".addon.files", "addon-files"),
    MOST_USED("Most Used", ".addon.sort.mostused", "addon-most-used"),
    HOME_ASSISTANT("Home Assistant", ".addon.homeassistant", "addon-home-assistant"),
    PROXMOX("Proxmox", ".addon.proxmox", "addon-proxmox"),
    CALENDAR("Calendar", ".addon.calendar", "addon-calendar", catalogVersion = 2),
    WEATHER("Weather", ".addon.weather", "addon-weather", catalogVersion = 2),
    NOTIFICATIONS("Notifications & Media", ".addon.notifications", "addon-notifications", catalogVersion = 2);

    fun packageName(channel: UpdateChannel) = BASE_PACKAGE + suffix + channel.packageSuffix
    fun assetName(channel: UpdateChannel) = "$filePrefix-${channel.assetSuffix}.apk"
}

@Serializable
internal data class PublishedUpdate(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val tag: String,
    val size: Long,
    val sha256: String,
)

@Serializable
private data class UpdateManifest(val schemaVersion: Int, val packages: List<PublishedUpdate>)

internal data class InstalledUpdateProduct(
    val product: UpdateProduct,
    val versionCode: Long,
    val versionName: String,
    val signer: String?,
)

internal data class UpdateRow(
    val installed: InstalledUpdateProduct,
    val compatible: Boolean,
    val available: PublishedUpdate?,
)

private val digestPattern = Regex("[0-9a-f]{64}")
private val updateTagPattern = Regex("modular-updates-[0-9]{1,20}-[0-9]{1,6}")
internal fun readUpdateManifest(text: String): Map<String, PublishedUpdate> {
    val manifest = Json.decodeFromString<UpdateManifest>(text)
    require(manifest.schemaVersion in 1..2)
    val knownPackages = buildSet {
        UpdateProduct.entries.filter { it.catalogVersion <= manifest.schemaVersion }.forEach { product ->
            UpdateChannel.entries.forEach { add(product.packageName(it)) }
        }
    }
    require(manifest.packages.size <= knownPackages.size)
    val entries = manifest.packages.associateBy(PublishedUpdate::packageName)
    require(entries.size == manifest.packages.size && entries.keys.all { it in knownPackages })
    require(entries.values.all {
        it.versionCode > 0 && it.versionName.isNotBlank() && it.versionName.length <= 80 &&
            updateTagPattern.matches(it.tag) && it.size in 1..MAX_APK_BYTES && digestPattern.matches(it.sha256)
    })
    return entries
}

internal fun availableUpdates(
    installed: List<InstalledUpdateProduct>,
    channel: UpdateChannel,
    published: Map<String, PublishedUpdate>,
): List<UpdateRow> = installed.map { item ->
    val compatible = item.signer == channel.signer
    val candidate = published[item.product.packageName(channel)]
    UpdateRow(item, compatible, candidate?.takeIf { compatible && it.versionCode > item.versionCode })
}

internal fun updateDownloadUrl(product: UpdateProduct, channel: UpdateChannel, update: PublishedUpdate): String {
    require(update.packageName == product.packageName(channel) && updateTagPattern.matches(update.tag))
    return "$REPOSITORY/releases/download/${update.tag}/${product.assetName(channel)}"
}
