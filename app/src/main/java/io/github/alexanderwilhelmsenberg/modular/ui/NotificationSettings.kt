package io.github.alexanderwilhelmsenberg.modular.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.alexanderwilhelmsenberg.modular.addon.notifications.NotificationPreferences
import io.github.alexanderwilhelmsenberg.modular.addon.notifications.NotificationsActivity
import io.github.alexanderwilhelmsenberg.modular.addon.notifications.QuietHours
import io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

@Composable
internal fun NotificationSettings(apps: List<LaunchableApp>, onOpenQuietHours: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { NotificationPreferences(context) }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val access = remember(prefs, lifecycleState) { prefs.hasNotificationAccess() }
    var previews by remember { mutableStateOf(prefs.previews) }
    var countsOnly by remember { mutableStateOf(prefs.countsOnly) }
    var media by remember { mutableStateOf(prefs.media) }
    var digestEnabled by remember { mutableStateOf(prefs.digest.enabled) }
    var allowed by remember { mutableStateOf(prefs.allowed) }
    var chooseApps by rememberSaveable { mutableStateOf(false) }
    fun enableDigest(enabled: Boolean) {
        prefs.setDigestEnabled(enabled)
        digestEnabled = enabled
    }
    val requestDigestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) enableDigest(true)
    }

    SettingsRow(
        if (access) "Manage notification access" else "Allow notification access",
        if (access) "Android notification access is enabled" else "Allow Modular to read notifications from the apps you select",
        SettingsIcon.NOTIFICATIONS,
        Modifier.testTag("notification-access"),
        onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
    )
    SettingsRow("Inbox", "View active notifications from your selected apps", SettingsIcon.FOLDER,
        onClick = { context.startActivity(Intent(context, NotificationsActivity::class.java)) })
    SettingsRow("Allowed apps", "${allowed.size} selected", SettingsIcon.APPS,
        Modifier.testTag("notification-allowed-apps"), onClick = { chooseApps = true })
    SettingsSectionLabel("Previews and media")
    NotificationSettingToggle("Previews in Modular", "Show notification previews on supported app rows and pop-ups", previews) {
        prefs.setPreviews(it)
        previews = it
    }
    NotificationSettingToggle("Show counts only", "Hide notification text in previews", countsOnly, enabled = previews) {
        prefs.setCountsOnly(it)
        countsOnly = it
    }
    NotificationSettingToggle("Now Playing controls", "Show playback controls for selected apps", media, icon = SettingsIcon.MEDIA) {
        prefs.setMedia(it)
        media = it
    }
    SettingsSectionLabel("Quiet digest")
    NotificationSettingToggle("Enable digest", "Receive a daily summary outside quiet hours", digestEnabled, icon = SettingsIcon.NOTIFICATIONS) { enabled ->
        if (enabled && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestDigestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            enableDigest(enabled)
        }
    }
    SettingsRow("Quiet hours", "Set a different start and end time for each day", SettingsIcon.CLOCK,
        Modifier.testTag("notification-quiet-hours"), onClick = onOpenQuietHours)
    if (chooseApps) {
        NotificationAppsDialog(apps, allowed, onDismiss = { chooseApps = false }) { app, enabled ->
            prefs.setAllowed(app, enabled)
            allowed = prefs.allowed
        }
    }
}

@Composable
private fun NotificationSettingToggle(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean = true,
    icon: SettingsIcon = SettingsIcon.ADVANCED,
    onChange: (Boolean) -> Unit,
) {
    SettingsRow(title, description, icon, enabled = enabled,
        onClick = { onChange(!checked) }, trailing = { Switch(checked, null, enabled = enabled) })
}

@Composable
private fun NotificationAppsDialog(
    apps: List<LaunchableApp>,
    allowed: Set<String>,
    onDismiss: () -> Unit,
    onChange: (String, Boolean) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val matchingApps = remember(apps, query) {
        val search = searchText(query)
        apps.filter { search in searchText(it.label) || search in it.key.packageName }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Allowed apps") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, label = { Text("Find an app") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                if (matchingApps.isEmpty()) {
                    Text("No matching apps")
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(matchingApps, key = { it.key.packageName }) { app ->
                            val pkg = app.key.packageName
                            val checked = pkg in allowed
                            SettingsRow(app.label, null, SettingsIcon.APPS,
                                onClick = { onChange(pkg, !checked) },
                                trailing = { Switch(checked, null) })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
internal fun NotificationQuietHoursSettings() {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val prefs = remember(context) { NotificationPreferences(context) }
    val use24Hour = DateFormat.is24HourFormat(context)
    val format = remember(locale, use24Hour) {
        DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a", locale)
    }
    val firstDay = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    var schedule by remember { mutableStateOf(prefs.digest) }
    var dayNumber by rememberSaveable { mutableIntStateOf(0) }

    Text(
        "Quiet hours pause the daily digest. An overnight period continues into the next morning.",
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
    )
    repeat(7) { index ->
        val day = firstDay.plus(index.toLong())
        val hours = schedule.quietHours(day)
        val summary = if (!hours.enabled || hours.startMinute == hours.endMinute) "Off" else {
            val span = "${format.time(hours.startMinute)} – ${format.time(hours.endMinute)}"
            if (hours.spansMidnight) "$span · next day" else span
        }
        SettingsRow(day.getDisplayName(TextStyle.FULL, locale), summary, SettingsIcon.CLOCK,
            Modifier.testTag("notification-quiet-day:${day.name}"), onClick = { dayNumber = day.value })
    }
    if (dayNumber != 0) {
        val day = DayOfWeek.of(dayNumber)
        QuietDayEditor(day, locale, schedule.quietHours(day), use24Hour, format, onDismiss = { dayNumber = 0 }) { hours ->
            prefs.setQuietHours(day, hours)
            schedule = prefs.digest
            dayNumber = 0
        }
    }
}

@Composable
private fun QuietDayEditor(
    day: DayOfWeek,
    locale: Locale,
    hours: QuietHours,
    use24Hour: Boolean,
    format: DateTimeFormatter,
    onDismiss: () -> Unit,
    onSave: (QuietHours) -> Unit,
) {
    val context = LocalContext.current
    val theme = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        android.R.style.Theme_Material_Dialog_Alert
    } else {
        android.R.style.Theme_Material_Light_Dialog_Alert
    }
    var enabled by rememberSaveable(day) { mutableStateOf(hours.enabled && hours.startMinute != hours.endMinute) }
    var start by rememberSaveable(day) { mutableIntStateOf(hours.startMinute) }
    var end by rememberSaveable(day) { mutableIntStateOf(hours.endMinute) }
    var pickingStart by rememberSaveable(day) { mutableStateOf<Boolean?>(null) }
    pickingStart?.let { isStart ->
        DisposableEffect(context, theme, isStart) {
            val time = if (isStart) start else end
            val picker = TimePickerDialog(context, theme, { _, hour, minute ->
                if (isStart) start = hour * 60 + minute else end = hour * 60 + minute
            }, time / 60, time % 60, use24Hour)
            picker.setTitle(if (isStart) "Start" else "End")
            picker.setOnDismissListener { pickingStart = null }
            picker.show()
            onDispose {
                picker.setOnDismissListener(null)
                picker.dismiss()
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(day.getDisplayName(TextStyle.FULL, locale)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Quiet hours")
                    Switch(enabled, onCheckedChange = { enabled = it }, modifier = Modifier.testTag("quiet-day-enabled"))
                }
                if (enabled) {
                    OutlinedButton(onClick = { pickingStart = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Start · ${format.time(start)}")
                    }
                    OutlinedButton(onClick = { pickingStart = false }, modifier = Modifier.fillMaxWidth()) {
                        Text("End · ${format.time(end)}")
                    }
                    if (start > end) Text("Ends the following morning", style = MaterialTheme.typography.bodySmall)
                    if (start == end) Text("Choose different start and end times", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(QuietHours(start, end, enabled)) }, enabled = !enabled || start != end,
                modifier = Modifier.testTag("quiet-day-save")) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun DateTimeFormatter.time(minute: Int): String = format(LocalTime.of(minute / 60, minute % 60))
