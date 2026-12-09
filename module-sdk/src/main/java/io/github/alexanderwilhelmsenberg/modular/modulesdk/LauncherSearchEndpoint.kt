package io.github.alexanderwilhelmsenberg.modular.modulesdk

import android.app.PendingIntent
import android.os.SystemClock
import io.github.alexanderwilhelmsenberg.modular.moduleapi.LauncherSearchContract
import io.github.alexanderwilhelmsenberg.modular.moduleapi.LauncherSearchContract.Row
import io.github.alexanderwilhelmsenberg.modular.moduleapi.capabilities.ILauncherSearchCapability
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean

/** A provider may search only after a scoped submit. Every call authenticates the owning Core. */
abstract class LauncherSearchEndpoint(
    private val instance: ModuleInstanceContext,
) : ILauncherSearchCapability.Stub() {
    private val queries = ConcurrentHashMap<String, AtomicBoolean>()

    final override fun listActions(): String {
        instance.enforceCallingCore()
        return LauncherSearchContract.encode(actions(), allowScopes = true)
    }

    final override fun queryScope(scopeId: String, query: String, requestId: String): String {
        instance.enforceCallingCore()
        LauncherSearchContract.requireId(scopeId)
        LauncherSearchContract.requireId(requestId)
        LauncherSearchContract.requireQuery(query)
        require(actions().any { it.id == scopeId && it.scope })
        check(slots.tryAcquire()) { "Provider search is busy" }
        val state = AtomicBoolean(false)
        val deadline = SystemClock.elapsedRealtime() + 2_500L
        fun cancelled() = state.get() || !instance.isActive || SystemClock.elapsedRealtime() > deadline
        try {
            check(queries.putIfAbsent(requestId, state) == null)
            val rows = this.query(scopeId, query, ::cancelled)
            check(!cancelled()) { "Provider search expired" }
            return LauncherSearchContract.encode(rows, allowScopes = false)
        } finally {
            queries.remove(requestId, state)
            slots.release()
        }
    }

    final override fun cancel(requestId: String) {
        instance.enforceCallingCore()
        LauncherSearchContract.requireId(requestId)
        queries[requestId]?.set(true)
    }

    final override fun openAction(actionId: String): PendingIntent? {
        instance.enforceCallingCore()
        LauncherSearchContract.requireId(actionId)
        return open(actionId)
    }

    protected abstract fun actions(): List<Row>
    protected open fun query(scopeId: String, query: String, cancelled: () -> Boolean): List<Row> = emptyList()
    protected abstract fun open(actionId: String): PendingIntent?

    private companion object {
        val slots = Semaphore(2)
    }
}
