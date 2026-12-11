package io.github.alexanderwilhelmsenberg.modular.addon.notifications

import io.github.alexanderwilhelmsenberg.modular.homefeatures.R
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.view.View
import io.github.alexanderwilhelmsenberg.modular.moduleapi.NotificationPreviewContract
import io.github.alexanderwilhelmsenberg.modular.moduleapi.NotificationPreviewContract.Summary
import io.github.alexanderwilhelmsenberg.modular.moduleapi.StandardCapabilities
import io.github.alexanderwilhelmsenberg.modular.moduleapi.capabilities.INotificationPreviewCapability
import io.github.alexanderwilhelmsenberg.modular.moduleapi.capabilities.INotificationPreviewObserver
import io.github.alexanderwilhelmsenberg.modular.modulesdk.BaseModuleService
import io.github.alexanderwilhelmsenberg.modular.modulesdk.ModuleInstanceContext
import io.github.alexanderwilhelmsenberg.modular.modulesdk.WorkspaceSurfaceEndpoint
import io.github.alexanderwilhelmsenberg.modular.modulesdk.WorkspaceSurfaceScope
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class NotificationsModuleService : BaseModuleService() {
    override val descriptorJson by lazy {
        resources.openRawResource(R.raw.notifications_module_descriptor).bufferedReader().use { it.readText() }
    }

    override fun createCapability(context: ModuleInstanceContext, capabilityId: String): IBinder? = when (capabilityId) {
        StandardCapabilities.NotificationPreview.wireValue -> NotificationPreviews(this, context)
        StandardCapabilities.WorkspaceGlance.wireValue -> MediaGlance(this, context)
        StandardCapabilities.WorkspaceSurface.wireValue -> object : WorkspaceSurfaceEndpoint(this@NotificationsModuleService, context) {
            override fun onCreateView(scope: WorkspaceSurfaceScope): View =
                NotificationInboxView(scope.context, host = scope)
        }
        else -> null
    }
}

private class NotificationPreviews(
    private val context: Context,
    private val instance: ModuleInstanceContext,
) : INotificationPreviewCapability.Stub() {
    private data class Preview(val ref: NotificationRef, val packageName: String, val expiresAt: Long)
    private val tickets = linkedMapOf<String, Preview>()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val lock = Any()
    private var observation: Pair<IBinder, Job>? = null

    init { instance.onRevoke { scope.cancel(); synchronized(lock) { tickets.clear(); observation = null } } }

    override fun summaries(packages: Array<out String>): String = authenticated {
        val requested = packages.toList()
        NotificationPreviewContract.requirePackages(requested)
        val prefs = NotificationPreferences(context)
        val records = if (prefs.previews) NotificationAccess.active(context, prefs.allowed.intersect(requested.toSet()))
            else emptyList()
        val rows = records.groupBy(LiveNotification::packageName).values.map { group ->
            val newest = group.first()
            Summary(newest.packageName, group.size, newest.publicText()
                ?.takeIf { !prefs.countsOnly }?.take(NotificationPreviewContract.MAX_TEXT),
                register(newest))
        }
        NotificationPreviewContract.encode(rows, requested)
    }

    private fun register(record: LiveNotification): String = synchronized(lock) {
        val now = SystemClock.elapsedRealtime()
        tickets.entries.removeAll { it.value.expiresAt <= now }
        val id = tickets.entries.firstOrNull { it.value.ref == record.ref }?.key ?: UUID.randomUUID().toString()
        tickets[id] = Preview(record.ref, record.packageName, now + 30_000L)
        while (tickets.size > NotificationPreviewContract.MAX_PACKAGES * 2) tickets.remove(tickets.keys.first())
        id
    }

    override fun openPreview(packageName: String, itemId: String): PendingIntent? = authenticated {
        val packages = listOf(packageName)
        NotificationPreviewContract.requirePackages(packages)
        NotificationPreviewContract.requireItemId(itemId)
        val ticket = synchronized(lock) { tickets[itemId] }?.takeIf {
            it.expiresAt > SystemClock.elapsedRealtime() && it.packageName == packageName
        } ?: return@authenticated null
        val prefs = NotificationPreferences(context)
        if (!prefs.previews || packageName !in prefs.allowed ||
            NotificationAccess.active(context, setOf(packageName)).none { it.ref == ticket.ref })
            return@authenticated null
        detailIntent(context, ticket.ref, fromPreview = true)
    }

    override fun observe(observer: INotificationPreviewObserver) = authenticated {
        synchronized(lock) {
            observation?.second?.cancel()
            val job = scope.launch {
                NotificationAccess.revisions.collect {
                    try {
                        if (instance.isActive) observer.onPreviewsChanged()
                    } catch (_: android.os.RemoteException) {
                        cancel()
                    }
                }
            }
            observation = observer.asBinder() to job
        }
    }

    override fun unobserve(observer: INotificationPreviewObserver) = authenticated {
        synchronized(lock) {
            if (observation?.first == observer.asBinder()) {
                observation?.second?.cancel()
                observation = null
            }
        }
    }

    private fun <T> authenticated(operation: () -> T): T {
        instance.enforceCallingCore()
        val caller = Binder.clearCallingIdentity()
        return try {
            operation().also { instance.checkActive() }
        } finally {
            Binder.restoreCallingIdentity(caller)
        }
    }
}

internal fun detailIntent(context: Context, ref: NotificationRef, fromPreview: Boolean = false): PendingIntent {
    val ticket = DetailHandoffs.issue(ref, fromPreview)
    val options = if (Build.VERSION.SDK_INT >= 35) {
        ActivityOptions.makeBasic().setPendingIntentCreatorBackgroundActivityStartMode(
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
        ).toBundle()
    } else null
    return PendingIntent.getActivity(context, 0,
        Intent(context, NotificationDetailActivity::class.java).setIdentifier(ticket)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(NotificationDetailActivity.EXTRA_TICKET, ticket),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT, options)
}

internal object DetailHandoffs {
    data class Handoff(val ref: NotificationRef, val fromPreview: Boolean, val expiresAt: Long)
    private val entries = linkedMapOf<String, Handoff>()

    @Synchronized
    fun issue(ref: NotificationRef, fromPreview: Boolean): String {
        val now = SystemClock.elapsedRealtime()
        entries.entries.removeAll { it.value.expiresAt <= now }
        while (entries.size >= 48) entries.remove(entries.keys.first())
        val token = UUID.randomUUID().toString()
        entries[token] = Handoff(ref, fromPreview, now + 30_000L)
        return token
    }

    @Synchronized
    fun take(token: String): Handoff? =
        entries.remove(token)?.takeIf { it.expiresAt > SystemClock.elapsedRealtime() }
}
