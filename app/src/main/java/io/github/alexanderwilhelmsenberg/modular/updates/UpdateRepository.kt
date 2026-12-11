package io.github.alexanderwilhelmsenberg.modular.updates

import io.github.alexanderwilhelmsenberg.modular.modules.BuiltInHomeFeature
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal const val UPDATE_CACHE_DIRECTORY = "official-updates"

internal class UpdateRepository(private val context: Context) {
    val channel = UpdateChannel.forCorePackage(context.packageName)
    private val manifest = AtomicFile(File(context.noBackupFilesDir, "updates-v1.json"))
    private val manager = context.packageManager

    @Suppress("DEPRECATION")
    suspend fun installed(): List<InstalledUpdateProduct> = withContext(Dispatchers.IO) {
        UpdateProduct.entries.mapNotNull { product ->
            if (BuiltInHomeFeature.isLegacyPackage(product.packageName(channel))) return@mapNotNull null
            val info = try {
                manager.getPackageInfo(product.packageName(channel), PackageManager.GET_SIGNING_CERTIFICATES)
            } catch (_: PackageManager.NameNotFoundException) {
                return@mapNotNull null
            }
            InstalledUpdateProduct(product, info.longVersionCode, info.versionName.orEmpty(), info.signer())
        }
    }

    suspend fun cachedManifest(): Map<String, PublishedUpdate> = withContext(Dispatchers.IO) {
        try {
            readUpdateManifest(manifest.openRead().use { it.readLimitedManifest() })
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun fetchManifest(): Map<String, PublishedUpdate> = withContext(Dispatchers.IO) {
        val text = try {
            downloadManifest(UPDATE_MANIFEST_URL)
        } catch (_: FileNotFoundException) {
            downloadManifest(LEGACY_UPDATE_MANIFEST_URL)
        }
        val updates = readUpdateManifest(text)
        val output = manifest.startWrite()
        try {
            output.write(text.encodeToByteArray())
            manifest.finishWrite(output)
        } catch (failure: IOException) {
            manifest.failWrite(output)
            throw failure
        }
        updates
    }

    private fun downloadManifest(url: String): String = openUpdateConnection(url) { connection ->
        connection.inputStream.use { it.readLimitedManifest() }
    }

    @Suppress("DEPRECATION")
    suspend fun download(
        product: UpdateProduct,
        update: PublishedUpdate,
        progress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, UPDATE_CACHE_DIRECTORY)
        check(directory.isDirectory || directory.mkdirs())
        val finalFile = File(directory, product.assetName(channel))
        val temporary = File.createTempFile("download-", ".apk", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            openUpdateConnection(updateDownloadUrl(product, channel, update)) { connection ->
                if (connection.contentLengthLong >= 0 && connection.contentLengthLong != update.size) {
                    throw IOException("The download size differs from the release.")
                }
                connection.inputStream.use { input ->
                    temporary.outputStream().buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var count = 0L
                        var lastPercent = -1
                        while (true) {
                            coroutineContext.ensureActive()
                            val length = input.read(buffer)
                            if (length == -1) break
                            count += length
                            if (count > update.size) throw IOException("The APK is larger than expected.")
                            digest.update(buffer, 0, length)
                            output.write(buffer, 0, length)
                            val percent = (100 * count / update.size).toInt()
                            if (percent != lastPercent) {
                                progress(percent / 100f)
                                lastPercent = percent
                            }
                        }
                        if (count != update.size || digest.digest().hex() != update.sha256) {
                            throw IOException("The APK did not match the published checksum.")
                        }
                    }
                }
            }

            val info = manager.getPackageArchiveInfo(temporary.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            val current = manager.getPackageInfo(update.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            if (info == null || info.packageName != update.packageName || info.longVersionCode != update.versionCode ||
                info.longVersionCode <= current.longVersionCode || info.signer() != channel.signer ||
                current.signer() != channel.signer) {
                throw IOException("The APK does not match the installed app.")
            }
            check(temporary.renameTo(finalFile)) { "Could not stage the verified APK." }
            finalFile
        } finally {
            temporary.delete()
        }
    }

    private fun PackageInfo.signer(): String? = signingInfo?.apkContentsSigners?.singleOrNull()?.toByteArray()?.let {
        MessageDigest.getInstance("SHA-256").digest(it).hex()
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun java.io.InputStream.readLimitedManifest(): String {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count == -1) return bytes.toString(Charsets.UTF_8.name())
            if (bytes.size() + count > MAX_MANIFEST_BYTES) throw IOException("The update catalog is too large.")
            bytes.write(buffer, 0, count)
        }
    }

    private inline fun <T> openUpdateConnection(url: String, body: (HttpsURLConnection) -> T): T {
        var uri = URI(url)
        repeat(5) {
            if (uri.scheme != "https" || uri.host !in githubHosts || uri.rawUserInfo != null || uri.port !in setOf(-1, 443)) {
                throw IOException("GitHub redirected outside its release download hosts.")
            }
            val connection = uri.toURL().openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                connection.setRequestProperty("Accept-Encoding", "identity")
                when (val status = connection.responseCode) {
                    200 -> return body(connection)
                    404 -> throw FileNotFoundException("GitHub could not find the release download.")
                    301, 302, 303, 307, 308 -> {
                        val location = connection.getHeaderField("Location") ?: throw IOException("Missing GitHub redirect.")
                        uri = uri.resolve(location)
                    }
                    else -> throw IOException("GitHub returned HTTP $status.")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many GitHub redirects.")
    }

    private companion object {
        val githubHosts = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")
    }
}
