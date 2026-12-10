package io.github.alexanderwilhelmsenberg.modular.modulesdk

import android.app.PendingIntent
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.SystemClock
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Snapshot
import io.github.alexanderwilhelmsenberg.modular.moduleapi.capabilities.IWorkspaceGlanceCapability
import java.util.UUID
import java.util.concurrent.Semaphore

/** Explicit provider Activity entry point for a user-selected glance action. */
fun glanceActivityIntent(context: Context, requestCode: Int, intent: Intent): PendingIntent {
    require(intent.component?.packageName == context.packageName) { "Glance Activity must belong to the provider" }
    val options = if (Build.VERSION.SDK_INT >= 35) {
        ActivityOptions.makeBasic().setPendingIntentCreatorBackgroundActivityStartMode(
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
        ).toBundle()
    } else null
    return PendingIntent.getActivity(context, requestCode, Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT, options)
}

/** Authenticates snapshots and ties each opaque action token to one instance and published state. */
abstract class GlanceEndpoint(
    private val instance: ModuleInstanceContext,
) : IWorkspaceGlanceCapability.Stub() {
    private data class Lease(val snapshot: Snapshot, val ids: Map<String, String>, val expiry: Long)
    @Volatile private var lease: Lease? = null

    init { instance.onRevoke { lease = null } }

    final override fun getSnapshot(): String = authenticated {
        val current = snapshot()
        // Validate provider action IDs before replacing them with opaque single-instance tokens.
        GlanceContract.encode(current)
        val now = SystemClock.elapsedRealtime()
        val previous = lease?.takeIf { it.snapshot == current && it.expiry > now }
        val ids = previous?.ids ?: current.actions.associate { it.id to UUID.randomUUID().toString() }
        lease = Lease(current, ids, now + current.refreshAfterMillis + 5_000L)
        GlanceContract.encode(current.copy(actions = current.actions.map { it.copy(id = ids.getValue(it.id)) }))
    }

    final override fun performAction(actionToken: String): PendingIntent? = authenticated {
        GlanceContract.requireActionId(actionToken)
        val current = requireNotNull(lease?.takeIf { it.expiry > SystemClock.elapsedRealtime() }) {
            "Glance action expired"
        }
        val action = requireNotNull(current.ids.entries.firstOrNull { it.value == actionToken }) {
            "Glance action expired"
        }
        check(snapshot() == current.snapshot && instance.isActive && lease === current) { "Glance action changed" }
        // Subclasses must resolve live state again when an action targets a transient system resource.
        perform(action.key)
    }

    private fun <T> authenticated(block: () -> T): T {
        instance.enforceCallingCore()
        check(calls.tryAcquire()) { "Glance provider is busy" }
        val identity = Binder.clearCallingIdentity()
        return try {
            block().also { check(instance.isActive) { "Glance instance closed" } }
        } finally {
            Binder.restoreCallingIdentity(identity)
            calls.release()
        }
    }

    protected abstract fun snapshot(): Snapshot

    /** For navigation, return an immutable Activity PendingIntent owned by the provider package. */
    protected open fun perform(actionId: String): PendingIntent? = null

    private companion object {
        val calls = Semaphore(2)
    }
}
