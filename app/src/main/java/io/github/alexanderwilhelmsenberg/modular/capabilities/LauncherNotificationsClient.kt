package io.github.alexanderwilhelmsenberg.modular.capabilities

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import io.github.alexanderwilhelmsenberg.modular.moduleapi.NotificationPreviewContract
import io.github.alexanderwilhelmsenberg.modular.moduleapi.NotificationPreviewContract.Summary
import io.github.alexanderwilhelmsenberg.modular.moduleapi.capabilities.INotificationPreviewCapability
import io.github.alexanderwilhelmsenberg.modular.moduleapi.capabilities.INotificationPreviewObserver
import io.github.alexanderwilhelmsenberg.modular.ui.SurfaceBinderCalls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** Only visible personal-profile rows are requested. Contents are never written to disk. */
internal class LauncherNotificationsClient(
    private val context: Context,
    private val router: CapabilityRouter,
) {
    fun summaries(route: CapabilityRoute, packages: List<String>): Flow<List<Summary>> = flow {
        if (packages.isEmpty()) return@flow
        val binder = call { endpoint(route) } ?: return@flow
        val invalidations = Channel<Unit>(Channel.CONFLATED)
        val observer = object : INotificationPreviewObserver.Stub() {
            override fun onPreviewsChanged() { invalidations.trySend(Unit) }
        }
        val observing = call { binder.observe(observer); true } == true
        try {
            while (isCurrent(route)) {
                val summaries = call {
                    NotificationPreviewContract.decode(binder.summaries(packages.toTypedArray()), packages)
                }.orEmpty()
                emit(summaries.takeIf { isCurrent(route) }.orEmpty())
                withTimeoutOrNull(if (observing) 10_000L else 2_000L) { invalidations.receive() }
            }
            emit(emptyList())
        } finally {
            invalidations.close()
            // A revoked instance also cancels its subscription in the add-on.
            if (observing) kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                call { binder.unobserve(observer) }
            }
        }
    }

    suspend fun open(route: CapabilityRoute, summary: Summary): Boolean {
        val component = route.component ?: return false
        val intent = call { endpoint(route).openPreview(summary.packageName, summary.itemId) } ?: return false
        if (!isCurrent(route) || intent.creatorPackage != component.packageName ||
            intent.creatorUserHandle != Process.myUserHandle() ||
            Build.VERSION.SDK_INT >= 31 && (!intent.isImmutable || !intent.isActivity)) return false
        return try {
            val options = if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle() else null
            intent.send(context, 0, null, null, null, null, options)
            true
        } catch (_: PendingIntent.CanceledException) {
            false
        }
    }

    private fun isCurrent(route: CapabilityRoute): Boolean {
        val component = route.component ?: return false
        return route in router.routes.value && context.packageManager.checkSignatures(context.packageName,
            component.packageName) == PackageManager.SIGNATURE_MATCH
    }

    private fun endpoint(route: CapabilityRoute): INotificationPreviewCapability {
        check(isCurrent(route))
        val binder = runBlocking { router.acquireModuleBinder(route, "notification-previews", "{}").getOrThrow() }
        check(isCurrent(route))
        return INotificationPreviewCapability.Stub.asInterface(binder)
    }

    private suspend fun <T> call(block: () -> T): T? = try {
        SurfaceBinderCalls.run(1_400, call = block)
    } catch (_: TimeoutCancellationException) {
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
