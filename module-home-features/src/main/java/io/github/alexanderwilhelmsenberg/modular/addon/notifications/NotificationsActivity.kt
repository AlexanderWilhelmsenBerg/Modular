package io.github.alexanderwilhelmsenberg.modular.addon.notifications

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import io.github.alexanderwilhelmsenberg.modular.modulesdk.TrustedCorePolicy
import io.github.alexanderwilhelmsenberg.modular.modulesdk.WorkspaceSurfaceScope
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

const val ACTION_NOTIFICATION_SETTINGS = "io.github.alexanderwilhelmsenberg.modular.action.NOTIFICATION_SETTINGS"

internal fun Context.isCoreNotificationHost(): Boolean =
    packageName == TrustedCorePolicy.CORE_RELEASE_PACKAGE || packageName == TrustedCorePolicy.CORE_DEBUG_PACKAGE

internal fun notificationSettingsIntent(context: Context): Intent =
    if (context.isCoreNotificationHost()) {
        Intent(ACTION_NOTIFICATION_SETTINGS).setClassName(
            context.packageName, "${TrustedCorePolicy.CORE_RELEASE_PACKAGE}.MainActivity",
        )
    } else {
        Intent(context, NotificationsActivity::class.java).putExtra(NotificationsActivity.EXTRA_SETUP, true)
    }

class NotificationsActivity : Activity() {
    private var setup = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setup = savedInstanceState?.getBoolean("setup") ?: intent.getBooleanExtra(EXTRA_SETUP, false)
    }

    override fun onResume() { super.onResume(); render() }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("setup", setup)
        super.onSaveInstanceState(outState)
    }

    private fun render() {
        if (isFinishing) return
        if (isCoreNotificationHost()) {
            if (setup) {
                startActivity(notificationSettingsIntent(this))
                finish()
            } else {
                setContentView(NotificationInboxView(this) { startActivity(notificationSettingsIntent(this)) })
            }
            return
        }
        if (!setup) {
            setContentView(NotificationInboxView(this) { setup = true; render() })
            return
        }
        val prefs = NotificationPreferences(this)
        val body = notificationColumn()
        val access = NotificationAccess.notificationAccessGranted(this)
        val choices = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0,
        ).distinctBy { it.activityInfo.packageName }
            .filterNot { it.activityInfo.packageName == packageName }
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second })
        body.heading("Notifications & Media")
        body.button("Inbox") { setup = false; render() }
        body.text(if (access) "Notification access granted" else "Notification access is required to read selected apps.")
        body.button(if (access) "Manage notification access" else "Allow notification access") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        body.toggle("Previews in Modular", prefs.previews, prefs::setPreviews)
        body.toggle("Show counts only", prefs.countsOnly, prefs::setCountsOnly)
        body.toggle("Now Playing controls", prefs.media, prefs::setMedia)
        body.heading("Quiet digest")
        body.text("Summarize active notifications from selected apps once per day outside quiet hours.")
        body.toggle("Enable digest", prefs.digest.enabled) { enabled ->
            if (enabled && Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), DIGEST_PERMISSION)
            } else setDigestEnabled(enabled)
            render()
        }
        fun chooseHour(start: Boolean) {
            val hours = prefs.digest.defaultQuietHours
            val minute = if (start) hours.startMinute else hours.endMinute
            TimePickerDialog(this, { _, hour, minuteOfHour ->
                val selection = hour * 60 + minuteOfHour
                prefs.setDailyQuietHours(if (start) hours.copy(startMinute = selection) else hours.copy(endMinute = selection))
                render()
            }, minute / 60, minute % 60, true).show()
        }
        body.button("Quiet hours start · ${formatTime(prefs.digest.defaultQuietHours.startMinute)}") { chooseHour(true) }
        body.button("Quiet hours end · ${formatTime(prefs.digest.defaultQuietHours.endMinute)}") { chooseHour(false) }
        body.heading("Allowed apps")
        body.text("Choose the apps that appear in previews, the inbox, the digest and Now Playing.")
        val appChoices = notificationColumn(0)
        fun showApps(query: String) {
            appChoices.removeAllViews()
            for ((pkg, label) in choices.filter { (_, label) -> label.contains(query, ignoreCase = true) }) {
                appChoices.addView(CheckBox(this).apply {
                    text = label
                    isChecked = pkg in prefs.allowed
                    setOnCheckedChangeListener { _, checked -> prefs.setAllowed(pkg, checked) }
                })
            }
        }
        val search = EditText(this).apply {
            hint = "Find an app"
            isSingleLine = true
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    showApps(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
        }
        body.addView(search)
        body.addView(appChoices)
        showApps("")
        setContentView(ScrollView(this).apply { addView(body); isFocusableInTouchMode = true; requestFocus() })
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == DIGEST_PERMISSION) {
            setDigestEnabled(grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            render()
        }
    }

    private fun setDigestEnabled(enabled: Boolean) {
        val prefs = NotificationPreferences(this)
        prefs.setDigestEnabled(enabled)
    }

    companion object {
        const val EXTRA_SETUP = "setup"
        private const val DIGEST_PERMISSION = 4
    }
}

fun notificationInbox(context: Context, openSettings: () -> Unit): View =
    NotificationInboxView(context, setup = openSettings)

internal class NotificationInboxView(
    context: Context,
    private val host: WorkspaceSurfaceScope? = null,
    private val setup: (() -> Unit)? = null,
) : ScrollView(context) {
    private val body = context.notificationColumn()
    private var observation: Job? = null

    init { addView(body) }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        observation = CoroutineScope(Dispatchers.Main.immediate).launch {
            NotificationAccess.revisions.collect { render() }
        }
    }

    override fun onDetachedFromWindow() {
        observation?.cancel()
        observation = null
        super.onDetachedFromWindow()
    }

    private fun render() {
        body.removeAllViews()
        body.heading("Inbox")
        val prefs = NotificationPreferences(context)
        val access = NotificationAccess.notificationAccessGranted(context)
        val available = NotificationAccess.available(context)
        body.button("Settings") {
            if (setup != null) setup.invoke() else context.startActivity(
                notificationSettingsIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        val heading = when {
            !NotificationAccess.isUnlocked(context) -> "Unlock to see selected notifications."
            !access -> "Enable notification access in Settings."
            !available -> "Waiting for Android notification access."
            prefs.allowed.isEmpty() -> "Choose allowed apps in Settings."
            else -> null
        }
        if (heading != null) {
            body.text(heading)
            return
        }
        val records = NotificationAccess.active(context, prefs.allowed)
        if (records.isEmpty()) body.text("No active notifications.")
        val time = DateFormat.getTimeInstance(DateFormat.SHORT)
        for ((pkg, entries) in records.groupBy(LiveNotification::packageName)) {
            body.heading(context.applicationLabel(pkg))
            for (record in entries.take(16)) {
                val line = record.publicText()?.take(160) ?: "Notification"
                val label = "${time.format(Date(record.dateMillis))} · $line"
                body.addView(InboxNotificationButton(context, if (record.value.isClearable) ({
                    if (!NotificationAccess.dismiss(context, record.ref)) {
                        Toast.makeText(context, "Notification is unavailable", Toast.LENGTH_SHORT).show()
                    }
                }) else null).apply {
                    text = label
                    isAllCaps = false
                    setOnClickListener { open(record.ref) }
                })
            }
        }
    }

    private fun open(ref: NotificationRef) {
        val embeddedHost = host
        if (embeddedHost != null && Build.VERSION.SDK_INT >= 33) {
            val shown = runCatching {
                val dialog = embeddedHost.configureDialog(Dialog(context))
                dialog.setContentView(NotificationDetailView(context, ref, fromPreview = false, close = dialog::dismiss))
                dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                dialog.show()
                dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
            }.isSuccess
            if (shown) return
        }
        if (!sendNotificationIntent(context, detailIntent(context, ref))) {
            Toast.makeText(context, "Notification is unavailable", Toast.LENGTH_SHORT).show()
        }
    }
}

/** Horizontal drag dismisses a clearable row. Vertical movement remains available to the list. */
private class InboxNotificationButton(context: Context, private val dismiss: (() -> Unit)?) : Button(context) {
    private var startX = 0f
    private var startY = 0f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (dismiss != null) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = event.x; startY = event.y }
                MotionEvent.ACTION_UP -> {
                    val horizontal = kotlin.math.abs(event.x - startX)
                    val vertical = kotlin.math.abs(event.y - startY)
                    if (horizontal >= 64 * resources.displayMetrics.density && horizontal > 1.5f * vertical) {
                        val cancel = MotionEvent.obtain(event)
                        try { cancel.action = MotionEvent.ACTION_CANCEL; super.onTouchEvent(cancel) }
                        finally { cancel.recycle() }
                        dismiss()
                        return true
                    }
                }
            }
        }
        return super.onTouchEvent(event)
    }
}

class NotificationDetailActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val handoff = intent.getStringExtra(EXTRA_TICKET)?.let(DetailHandoffs::take)
        setContentView(NotificationDetailView(this, handoff?.ref, handoff?.fromPreview == true, ::finish))
    }

    companion object { internal const val EXTRA_TICKET = "notification_detail_ticket" }
}

/** One provider-owned, transient editor for embedded and standalone detail. */
private class NotificationDetailView(
    context: Context,
    private val ref: NotificationRef?,
    private val fromPreview: Boolean,
    private val close: () -> Unit,
) : ScrollView(context) {
    private val body = context.notificationColumn()
    private var observation: Job? = null
    private var replyEnabled = false

    init { addView(body); render() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        observation = CoroutineScope(Dispatchers.Main.immediate).launch {
            NotificationAccess.revisions.collect { validateVisibleItem() }
        }
    }

    override fun onDetachedFromWindow() {
        observation?.cancel()
        observation = null
        super.onDetachedFromWindow()
    }

    private fun current(): LiveNotification? {
        if (ref == null) return null
        val prefs = NotificationPreferences(context)
        if (fromPreview && !prefs.previews) return null
        return NotificationAccess.active(context, prefs.allowed).firstOrNull { it.ref == ref }
    }

    private fun validateVisibleItem() {
        val item = current()
        if (item == null || (replyEnabled && !NotificationAccess.canReply(context, item.ref))) render()
    }

    private fun render() {
        val item = current()
        replyEnabled = false
        body.removeAllViews()
        if (item == null) {
            body.heading("Notification unavailable")
            body.button("Close", close)
        } else {
            val ref = item.ref
            body.heading(context.applicationLabel(item.packageName))
            item.detailText()?.take(1_000)?.let { body.text(it) }
            if (item.value.notification.contentIntent != null) body.button("Open") {
                if (current() != null && NotificationAccess.open(context, ref)) close() else rejected()
            }
            if (item.value.isClearable) body.button("Dismiss") {
                if (current() != null && NotificationAccess.dismiss(context, ref)) close() else rejected()
            }
            if (NotificationAccess.canReply(context, ref)) {
                replyEnabled = true
                val draft = EditText(context).apply {
                    hint = "Reply"
                    isSaveEnabled = false
                    filters = arrayOf(android.text.InputFilter.LengthFilter(2_000))
                    maxLines = 5
                }
                body.addView(draft)
                body.button("Send") {
                    if (draft.text.isNullOrBlank()) return@button
                    if (current() != null && NotificationAccess.reply(context, ref, draft.text.toString())) close()
                    else rejected()
                }
            }
            body.button("Close", close)
        }
    }

    private fun rejected() {
        Toast.makeText(context, "This notification changed or the action is unavailable.", Toast.LENGTH_LONG).show()
        if (current() == null) render()
    }
}

internal fun Context.applicationLabel(pkg: String): String = try {
    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
} catch (_: PackageManager.NameNotFoundException) {
    pkg
}

internal fun sendNotificationIntent(context: Context, intent: android.app.PendingIntent): Boolean = try {
    val options = if (Build.VERSION.SDK_INT >= 34) android.app.ActivityOptions.makeBasic()
        .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        .toBundle() else null
    intent.send(context, 0, null, null, null, null, options)
    true
} catch (_: android.app.PendingIntent.CanceledException) {
    false
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

internal fun Context.notificationColumn(padding: Int = 20) =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val dp = (resources.displayMetrics.density * padding).toInt()
        setPadding(dp, dp, dp, dp)
    }

internal fun LinearLayout.heading(value: String) {
    addView(TextView(context).apply { text = value; textSize = 23f; if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true })
}

internal fun LinearLayout.text(value: String) {
    addView(TextView(context).apply { text = value; textSize = 16f })
}

internal fun LinearLayout.button(value: String, onClick: () -> Unit) {
    addView(Button(context).apply { text = value; isAllCaps = false; setOnClickListener { onClick() } })
}

private fun LinearLayout.toggle(value: String, checked: Boolean, update: (Boolean) -> Unit) {
    addView(Switch(context).apply {
        text = value
        isChecked = checked
        setOnCheckedChangeListener { _, enabled -> update(enabled) }
    })
}

private fun formatTime(minute: Int): String = String.format(Locale.getDefault(), "%02d:%02d", minute / 60, minute % 60)
