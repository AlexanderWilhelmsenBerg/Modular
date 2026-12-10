package io.github.alexanderwilhelmsenberg.modular.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.alexanderwilhelmsenberg.modular.moduleapi.NotificationPreviewContract.Summary

@Composable
internal fun NotificationPreviewRow(
    summary: Summary,
    wallpaperMode: Boolean,
    open: (Summary) -> Unit,
) {
    Text(
        text = summary.text ?: if (summary.count == 1) "1 notification" else "${summary.count} notifications",
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)
            .clickable(onClickLabel = "Open notification") { open(summary) }
            .padding(start = 60.dp, end = 40.dp, top = 3.dp, bottom = 10.dp)
            .testTag("notification-preview:${summary.packageName}"),
        color = if (wallpaperMode) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodySmall,
    )
}
