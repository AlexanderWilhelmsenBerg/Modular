package io.github.alexanderwilhelmsenberg.modular.addon.notifications

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.os.UserManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class NotificationRef(val key: String, val generation: Long)
internal data class LiveNotification(val value: StatusBarNotification, val generation: Long) {
    val ref get() = NotificationRef(value.key, generation)
    val packageName get() = value.packageName
    val dateMillis get() = value.postTime
    fun publicText(): String? {
        val notification = value.notification
        return if (notification.visibility == Notification.VISIBILITY_PUBLIC) notification.summaryText()
            else notification.publicVersion?.summaryText()
    }
    fun detailText(): String? = value.notification.summaryText()
}

private fun Notification.summaryText(): String? =
    (extras?.getCharSequence(Notification.EXTRA_TEXT) ?: extras?.getCharSequence(Notification.EXTRA_TITLE))
        ?.toString()?.replace(Regex("[\\p{Cc}\\p{Cf}\\s]+"), " ")?.trim()?.takeIf(String::isNotBlank)

internal object NotificationAccess {
    private val changes = MutableStateFlow(0L)
    val revisions = changes.asStateFlow()
    @Volatile private var listener: ModularNotificationListener? = null

    fun invalidate() { changes.update { it + 1 } }

    fun notificationAccessGranted(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(
            ComponentName(context, ModularNotificationListener::class.java),
        )

    fun isUnlocked(context: Context): Boolean =
        context.getSystemService(UserManager::class.java).isUserUnlocked &&
            context.getSystemService(PowerManager::class.java).isInteractive &&
            !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    fun available(context: Context): Boolean =
        listener != null && isUnlocked(context) && notificationAccessGranted(context)

    fun active(context: Context, allowed: Set<String>): List<LiveNotification> =
        if (allowed.isEmpty() || !available(context)) emptyList()
        else listener?.current(allowed).orEmpty()

    fun connect(service: ModularNotificationListener) {
        listener = service
        invalidate()
    }

    fun disconnect(service: ModularNotificationListener) {
        if (listener === service) listener = null
        invalidate()
    }

    fun allowedAppsChanged() {
        listener?.reloadAllowed()
        invalidate()
    }

    fun open(context: Context, ref: NotificationRef): Boolean =
        if (!available(context)) false else listener?.open(context, ref) == true

    fun dismiss(context: Context, ref: NotificationRef): Boolean =
        if (!available(context)) false else listener?.dismiss(context, ref) == true

    fun canReply(context: Context, ref: NotificationRef): Boolean =
        available(context) && listener?.canReply(context, ref) == true

    fun reply(context: Context, ref: NotificationRef, text: String): Boolean =
        text.isNotBlank() && text.length <= 2_000 && available(context) &&
            listener?.reply(context, ref, text) == true
}

class ModularNotificationListener : NotificationListenerService() {
    private val lock = Any()
    private val records = LinkedHashMap<String, LiveNotification>()
    private val replied = mutableSetOf<String>()
    private var generation = 0L
    private var receiverRegistered = false
    private val lockEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            reloadAllowed()
            NotificationAccess.invalidate()
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(lockEvents, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(lockEvents, filter)
        receiverRegistered = true
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        reloadAllowed()
        NotificationAccess.connect(this)
        DigestJob.schedule(this)
    }

    override fun onListenerDisconnected() {
        clear()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        clear()
        if (receiverRegistered) unregisterReceiver(lockEvents)
        super.onDestroy()
    }

    private fun clear() {
        synchronized(lock) { records.clear(); replied.clear() }
        NotificationAccess.disconnect(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) synchronized(lock) {
            replied.remove(sbn.key)
            records.remove(sbn.key)
            if (NotificationAccess.isUnlocked(this) && sbn.packageName in NotificationPreferences(this).allowed)
                remember(sbn)
        }
        NotificationAccess.invalidate()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null) synchronized(lock) { records.remove(sbn.key); replied.remove(sbn.key) }
        NotificationAccess.invalidate()
    }

    private fun eligible(sbn: StatusBarNotification): Boolean =
        sbn.user == Process.myUserHandle() && sbn.packageName != packageName &&
            sbn.notification.visibility != Notification.VISIBILITY_SECRET &&
            sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0

    private fun remember(sbn: StatusBarNotification) {
        if (!eligible(sbn)) return
        if (records.size == MAX_ACTIVE) {
            val oldest = records.values.minBy(LiveNotification::dateMillis).ref.key
            records.remove(oldest)
            replied.remove(oldest)
        }
        records[sbn.key] = LiveNotification(sbn, ++generation)
    }

    internal fun reloadAllowed() = synchronized(lock) {
        if (!NotificationAccess.isUnlocked(this)) {
            records.clear()
            replied.clear()
            return@synchronized
        }
        val allowed = NotificationPreferences(this).allowed
        val active = runCatching { activeNotifications }.getOrNull().orEmpty().asSequence()
            .filter { it.packageName in allowed && eligible(it) }.sortedByDescending { it.postTime }
            .take(MAX_ACTIVE).associateBy { it.key }
        records.keys.retainAll(active.keys)
        replied.retainAll(active.keys)
        active.values.filterNot { it.key in records }.forEach(::remember)
    }

    internal fun current(allowed: Set<String>): List<LiveNotification> = synchronized(lock) {
        records.values.filter { it.packageName in allowed }.sortedByDescending(LiveNotification::dateMillis)
    }

    private fun live(context: Context, ref: NotificationRef): StatusBarNotification? {
        val saved = records[ref.key]?.takeIf { it.generation == ref.generation } ?: return null
        if (saved.packageName !in NotificationPreferences(context).allowed || !NotificationAccess.available(context)) return null
        return runCatching { getActiveNotifications(arrayOf(ref.key)) }.getOrNull().orEmpty().singleOrNull()
            ?.takeIf { eligible(it) && it.postTime == saved.dateMillis &&
                it.notification.contentIntent == saved.value.notification.contentIntent &&
                it.notification.summaryText() == saved.value.notification.summaryText() &&
                freeFormReply(it.notification)?.actionIntent == freeFormReply(saved.value.notification)?.actionIntent }
    }

    private fun freeFormReply(notification: Notification): Notification.Action? =
        notification.actions.orEmpty().firstOrNull { action ->
            action.actionIntent != null && action.remoteInputs.orEmpty().any { it.allowFreeFormInput }
        }

    internal fun open(context: Context, ref: NotificationRef): Boolean {
        val intent = synchronized(lock) { live(context, ref)?.notification?.contentIntent } ?: return false
        return sendNotificationIntent(context, intent)
    }

    internal fun dismiss(context: Context, ref: NotificationRef): Boolean = synchronized(lock) {
        if (live(context, ref)?.isClearable != true) return false
        runCatching { cancelNotification(ref.key) }.isSuccess
    }

    internal fun canReply(context: Context, ref: NotificationRef): Boolean = synchronized(lock) {
        ref.key !in replied && live(context, ref)?.notification?.let(::freeFormReply) != null
    }

    internal fun reply(context: Context, ref: NotificationRef, text: String): Boolean = synchronized(lock) {
        if (ref.key in replied) return false
        val action = live(context, ref)?.notification?.let(::freeFormReply) ?: return false
        val input = action.remoteInputs.first { it.allowFreeFormInput }
        val intent = Intent()
        RemoteInput.addResultsToIntent(arrayOf(input), intent, Bundle().apply { putCharSequence(input.resultKey, text) })
        return try {
            action.actionIntent.send(context, 0, intent)
            replied.add(ref.key)
            true
        } catch (_: PendingIntent.CanceledException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private companion object { const val MAX_ACTIVE = 400 }
}
