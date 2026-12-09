package io.github.alexanderwilhelmsenberg.modular.capabilities

import android.app.ActivityOptions
import android.app.PendingIntent
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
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
    suspend fun list(source: LauncherSearchSource) = call(source, "metadata") { endpoint ->
        LauncherSearchContract.decode(endpoint.listActions(), allowScopes = true).map { ProviderSearchAction(source, it) }
    }

    suspend fun query(scope: ProviderSearchAction, query: String): List<ProviderSearchAction>? {
        if (!scope.row.scope || scope.expiresAt <= SystemClock.elapsedRealtime()) return null
        val id = UUID.randomUUID().toString()
        return call(scope.source, "query", onCancel = { it.cancel(id) }) { endpoint ->
            LauncherSearchContract.requireQuery(query)
            LauncherSearchContract.decode(endpoint.queryScope(scope.row.id, query, id), allowScopes = false)
                .map { ProviderSearchAction(scope.source, it) }
        }
    }

    suspend fun open(action: ProviderSearchAction): Boolean {
        if (action.row.scope || action.expiresAt <= SystemClock.elapsedRealtime()) return false
        val intent = call(action.source, "open") { it.openAction(action.row.id) } ?: return false
        if (!isAllowed(action.source) || intent.creatorPackage != action.source.component.packageName ||
            intent.creatorUserHandle != Process.myUserHandle() ||
            Build.VERSION.SDK_INT >= 31 && (!intent.isImmutable || !intent.isActivity)) return false
        return try {
            val options = if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                ).toBundle()
            } else null
            intent.send(null, 0, null, null, null, null, options)
            true
        } catch (_: PendingIntent.CanceledException) {
            false
        }
    }

    private suspend fun <T> call(
        source: LauncherSearchSource,
        stage: String,
        onCancel: (ILauncherSearchCapability) -> Unit = {},
        operation: (ILauncherSearchCapability) -> T,
    ): T? {
        val endpoint = java.util.concurrent.atomic.AtomicReference<ILauncherSearchCapability>()
        return try {
            val result = SurfaceBinderCalls.run(3_200) {
                check(searchSlots.tryAcquire()) { "Add-on search is busy" }
                try {
                    check(isAllowed(source)) { "Source changed before binding" }
                    val route = router.routes.value.first {
                        it.component == source.route.component && it.capability == source.route.capability &&
                            it.sessionId == source.route.sessionId
                    }
                    val binder = runBlocking {
                        router.acquireModuleBinder(route, source.instance?.id ?: "launcher-search",
                            source.instance?.configurationJson ?: "{}").getOrThrow()
                    }
                    val remote = ILauncherSearchCapability.Stub.asInterface(binder)
                    endpoint.set(remote)
                    check(isAllowed(source)) { "Source changed before dispatch" }
                    operation(remote)
                } finally {
                    searchSlots.release()
                }
            }
            result.takeIf { isAllowed(source) }
        } catch (_: TimeoutCancellationException) {
            Log.d("LauncherSearch", "Add-on $stage timed out")
            endpoint.get()?.let { runCatching { onCancel(it) } }
            null
        } catch (cancelled: CancellationException) {
            endpoint.get()?.let { runCatching { onCancel(it) } }
            throw cancelled
        } catch (failure: Exception) {
            val origin = failure.stackTrace.firstOrNull { it.className.startsWith("io.github.alexanderwilhelmsenberg.") }
            val detail = when (failure.message) {
                "Provider search expired" -> " (provider deadline)"
                "Provider search is busy" -> " (provider busy)"
                else -> ""
            }
            Log.d("LauncherSearch", "Add-on $stage failed (${failure.javaClass.simpleName})$detail at ${origin?.fileName}:${origin?.lineNumber}")
            null
        }
    }
    private companion object {
        val searchSlots = Semaphore(2)
    }
}
