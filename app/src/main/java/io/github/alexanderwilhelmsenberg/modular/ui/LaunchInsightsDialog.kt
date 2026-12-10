package io.github.alexanderwilhelmsenberg.modular.ui

import android.os.Process
import android.os.UserManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp
import io.github.alexanderwilhelmsenberg.modular.mostused.LocalMostUsedHistory
import io.github.alexanderwilhelmsenberg.modular.mostused.LocalMostUsedHistoryStore
import io.github.alexanderwilhelmsenberg.modular.mostused.launchInsights

@Composable
internal fun LaunchInsightsDialog(
    apps: List<LaunchableApp>,
    learningEnabled: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember(context) { LocalMostUsedHistoryStore(context) }
    val profileSerial = remember(context) {
        context.getSystemService(UserManager::class.java)?.getSerialNumberForUser(Process.myUserHandle())
            ?.takeIf { it >= 0L }
    }
    val history: LocalMostUsedHistory? by store.history.collectAsState(initial = null)
    val error by store.error.collectAsState()
    var days by rememberSaveable { mutableIntStateOf(7) }
    val insights = remember(apps, profileSerial, history, days) {
        if (profileSerial == null) emptyList() else
            history?.let { launchInsights(it, days, apps, profileSerial) }.orEmpty()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Launch insights") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Counts opens through Modular. Results stay on this device.",
                    style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 7, 30).forEach { period ->
                        FilterChip(selected = days == period, onClick = { days = period },
                            label = { Text(if (period == 1) "1 day" else "$period days") })
                    }
                }
                if (!learningEnabled) {
                    Text("Turn on Most Used to record new launches.", style = MaterialTheme.typography.bodySmall)
                }
                when {
                    profileSerial == null -> Text("This Android profile is unavailable.")
                    error != null -> Text("Could not load saved launch counts.")
                    history == null -> CircularProgressIndicator()
                    insights.isEmpty() -> Text("No launches recorded for this period.")
                    else -> {
                        val total = insights.sumOf { it.count }
                        Text(if (total == 1L) "1 recorded launch" else "$total recorded launches",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.testTag("launch-insights-total"))
                        insights.take(10).forEach { insight ->
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text(insight.app.label, Modifier.weight(1f))
                                Text(insight.count.toString())
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
