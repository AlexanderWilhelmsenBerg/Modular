package io.github.alexanderwilhelmsenberg.modular.updates

import android.os.SystemClock
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class UpdateState(
    val rows: List<UpdateRow> = emptyList(),
    val checking: Boolean = false,
    val checked: Boolean = false,
    val downloading: UpdateProduct? = null,
    val progress: Float = 0f,
    val checkError: String? = null,
    val installError: String? = null,
) {
    val updateCount get() = rows.count { it.available != null }
}

internal class UpdateController(private val repository: UpdateRepository, private val scope: CoroutineScope) {
    private val mutableState = MutableStateFlow(UpdateState())
    val state = mutableState.asStateFlow()
    private var published: Map<String, PublishedUpdate>? = null
    private var lastAttempt: Long? = null
    private var lastSuccess: Long? = null

    fun refresh(force: Boolean = false) {
        if (state.value.checking) return
        mutableState.update { it.copy(checking = true, checkError = if (force) null else it.checkError) }
        scope.launch {
            try {
                val installed = repository.installed()
                if (published == null) published = repository.cachedManifest()
                showRows(installed)
                if (installed.none { it.signer == repository.channel.signer }) {
                    mutableState.update { it.copy(checked = true) }
                    return@launch
                }
                val now = SystemClock.elapsedRealtime()
                val fresh = lastSuccess?.let { now - it < 15 * 60 * 1000L } == true
                val recentlyAttempted = lastAttempt?.let { now - it < 60 * 1000L } == true
                if (force || !fresh && !recentlyAttempted) {
                    lastAttempt = now
                    published = repository.fetchManifest()
                    lastSuccess = now
                    showRows(repository.installed())
                    mutableState.update { it.copy(checked = true, checkError = null) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(checkError = "Couldn’t check GitHub for updates. Try again.") }
            } finally {
                mutableState.update { it.copy(checking = false) }
            }
        }
    }

    fun install(product: UpdateProduct, openInstaller: (File) -> Unit) {
        if (state.value.downloading != null) return
        mutableState.update { it.copy(downloading = product, progress = 0f, installError = null) }
        scope.launch {
            try {
                val installed = repository.installed()
                val entries = published ?: repository.cachedManifest()
                val update = availableUpdates(installed, repository.channel, entries)
                    .firstOrNull { it.installed.product == product }?.available
                if (update == null) {
                    showRows(installed)
                    reportInstallError("Check for updates again to confirm this version is available.")
                    return@launch
                }
                val apk = repository.download(product, update) { fraction ->
                    mutableState.update { it.copy(progress = fraction) }
                }
                openInstaller(apk)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                reportInstallError("Couldn’t download, verify, or open the update. Try again.")
            } finally {
                mutableState.update { it.copy(downloading = null, progress = 0f) }
            }
        }
    }

    fun reportInstallError(message: String) {
        mutableState.update { it.copy(installError = message) }
    }

    private fun showRows(installed: List<InstalledUpdateProduct>) {
        val rows = availableUpdates(installed, repository.channel, published.orEmpty())
        mutableState.update { it.copy(rows = rows) }
    }
}
