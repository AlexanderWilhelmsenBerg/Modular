package io.github.alexanderwilhelmsenberg.modular.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.alexanderwilhelmsenberg.modular.updates.UpdateProduct
import io.github.alexanderwilhelmsenberg.modular.updates.UpdateState

@Composable
internal fun UpdateSettings(state: UpdateState, onCheck: () -> Unit, onInstall: (UpdateProduct) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = onCheck, enabled = !state.checking, modifier = Modifier.testTag("updates-check")) {
            Text(if (state.checking) "Checking…" else "Check for updates")
        }
        state.checkError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.installError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state.checked && state.checkError == null && state.updateCount == 0 && state.rows.any { it.compatible }) {
            Text("You’re up to date.")
        }
        for (row in state.rows) {
            val installed = row.installed
            HorizontalDivider()
            Text(installed.product.label, style = MaterialTheme.typography.titleMedium)
            Text(
                when {
                    !row.compatible -> "Installed build uses a different signing certificate."
                    row.available != null -> "Installed ${installed.versionName} · Available ${row.available.versionName}"
                    else -> "Installed ${installed.versionName}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.downloading == installed.product) {
                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                Text("Downloading · ${(100 * state.progress).toInt()}%")
            } else if (row.available != null) {
                Button(onClick = { onInstall(installed.product) }, enabled = state.downloading == null,
                    modifier = Modifier.testTag("update-${installed.product.name.lowercase()}")) {
                    Text("Update ${installed.product.label}")
                }
            }
        }
    }
}
