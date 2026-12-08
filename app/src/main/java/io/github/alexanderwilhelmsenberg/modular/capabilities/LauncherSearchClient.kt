package io.github.alexanderwilhelmsenberg.modular.capabilities

import android.app.PendingIntent
import android.os.Build
import android.os.Process
import android.os.SystemClock
import io.github.alexanderwilhelmsenberg.modular.composition.ModuleInstance
import io.github.alexanderwilhelmsenberg.modular.moduleapi.LauncherSearchContract
import io.github.alexanderwilhelmsenberg.modular.moduleapi.LauncherSearchContract.Row
import io.github.alexanderwilhelmsenberg.modular.moduleapi.capabilities.ILauncherSearchCapability
import io.github.alexanderwilhelmsenberg.modular.ui.SurfaceBinderCalls
import java.util.UUID
import java.util.concurrent.Semaphore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking

internal data class LauncherSearchSource(
    val route: CapabilityRoute,
    val instance: ModuleInstance?,
    val identity: String,
) {
    val component get() = checkNotNull(route.component)
    val name get() = instance?.name ?: route.descriptor?.displayName ?: component.packageName
    val stableId get() = component.flattenToString() + ":" + instance?.id.orEmpty()
    val grantKey get() = identity + "|" + stableId
}

internal data class ProviderSearchAction(
    val source: LauncherSearchSource,
    val row: Row,
    val expiresAt: Long = SystemClock.elapsedRealtime() + 120_000L,
)

internal class LauncherSearchClient(
    private val router: CapabilityRouter,
    private val isAllowed: (LauncherSearchSource) -> Boolean,
) {
    suspend fun list(source: LauncherSearchSource) = call(source) { endpoint ->
        LauncherSearchContract.decode(endpoint.listActions(), allowScopes = true).map { ProviderSearchAction(source, it) }
    }

    suspend fun query(scope: ProviderSearchAction, query: String): List<ProviderSearchAction>? {
        if (!scope.row.scope || scope.expiresAt <= SystemClock.elapsedRealtime()) return null
        val id = UUID.randomUUID().toString()
        return call(scope.source, onCancel = { it.cancel(id) }) { endpoint ->
            LauncherSearchContract.requireQuery(query)
            LauncherSearchContract.decode(endpoint.queryScope(scope.row.id, query, id), allowScopes = false)
                .map { ProviderSearchAction(scope.source, it) }
        }
    }

    suspend fun open(action: ProviderSearchAction): Boolean {
        if (action.row.scope || action.expiresAt <= SystemClock.elapsedRealtime()) return false
        val intent = call(action.source) { it.openAction(action.row.id) } ?: return false
        if (!isAllowed(action.source) || intent.creatorPackage != action.source.component.packageName ||
            intent.creatorUserHandle != Process.myUserHandle() ||
            Build.VERSION.SDK_INT >= 31 && (!intent.isImmutable || !intent.isActivity)) return false
        return try {
            intent.send()
            true
        } catch (_: PendingIntent.CanceledException) {
            false
        }
    }

    private suspend fun <T> call(
        source: LauncherSearchSource,
        onCancel: (ILauncherSearchCapability) -> Unit = {},
        operation: (ILauncherSearchCapability) -> T,
    ): T? {
        val endpoint = java.util.concurrent.atomic.AtomicReference<ILauncherSearchCapability>()
        return try {
            val result = SurfaceBinderCalls.run(3_200) {
                check(searchSlots.tryAcquire()) { "Add-on search is busy" }
                try {
                    check(isAllowed(source))
                    val binder = runBlocking {
                        router.acquireModuleBinder(source.route, source.instance?.id ?: "launcher-search",
                            source.instance?.configurationJson ?: "{}").getOrThrow()
                    }
                    val remote = ILauncherSearchCapability.Stub.asInterface(binder)
                    endpoint.set(remote)
                    check(isAllowed(source))
                    operation(remote)
                } finally {
                    searchSlots.release()
                }
            }
            result.takeIf { isAllowed(source) }
        } catch (_: TimeoutCancellationException) {
            endpoint.get()?.let { runCatching { onCancel(it) } }
            null
        } catch (cancelled: CancellationException) {
            endpoint.get()?.let { runCatching { onCancel(it) } }
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    private companion object {
        val searchSlots = Semaphore(2)
    }
}
