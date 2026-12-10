package io.github.alexanderwilhelmsenberg.modular.ui

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.alexanderwilhelmsenberg.modular.capabilities.CapabilityRoute
import io.github.alexanderwilhelmsenberg.modular.capabilities.GlancePlacement
import io.github.alexanderwilhelmsenberg.modular.capabilities.GlanceProvider
import io.github.alexanderwilhelmsenberg.modular.capabilities.WorkspaceGlances
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Icon
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Snapshot
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.State
import io.github.alexanderwilhelmsenberg.modular.moduleapi.StandardCapabilities
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
internal fun WorkspaceGlanceBlocks(
    placements: List<GlancePlacement>,
    routes: List<CapabilityRoute>,
    glances: WorkspaceGlances,
    active: Boolean,
    foreground: Color,
) {
    if (!active) return
    placements.forEach { placement ->
        key(placement.provider.component) {
            val route = routes.firstOrNull {
                it.capability == StandardCapabilities.WorkspaceGlance && it.component == placement.provider.component &&
                    it.providerId == placement.provider.providerId
            }
            GlanceBlock(placement, route, glances, foreground)
        }
    }
}

@Composable
private fun GlanceBlock(
    placement: GlancePlacement,
    route: CapabilityRoute?,
    glances: WorkspaceGlances,
    foreground: Color,
) {
    var snapshot by remember(placement, route) { mutableStateOf<Snapshot?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(placement, route) {
        val current = route ?: return@LaunchedEffect
        while (isActive) {
            val next = glances.snapshot(placement, current)
            snapshot = next
            delay(next?.refreshAfterMillis ?: GlanceContract.MIN_REFRESH_MILLIS)
        }
    }
    val current = snapshot
    if (current?.kind == GlanceContract.Kind.NOW_PLAYING && current.state == State.EMPTY) return
    val title = current?.title ?: placement.provider.label
    val subtitle = current?.subtitle ?: if (current == null) "Unavailable" else null
    val detail = current?.actions?.firstOrNull { it.icon == Icon.OPEN }
    val controls = current?.actions.orEmpty().filterNot { it == detail }
    val minorColor = foreground.copy(alpha = 0.76f)
    fun invoke(action: GlanceContract.Action) {
        val checkedRoute = route ?: return
        scope.launch {
            if (!glances.perform(placement, checkedRoute, action.id)) {
                Toast.makeText(context, "This action is no longer available", Toast.LENGTH_SHORT).show()
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 64.dp, bottom = 6.dp)
            .testTag("glance:${placement.provider.providerId}"),
    ) {
        Row(
            Modifier.fillMaxWidth().then(
                if (detail == null) Modifier else Modifier.clickable(
                    role = Role.Button, onClickLabel = detail.label, onClick = { invoke(detail) },
                ),
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlanceIcon(current?.icon ?: Icon.OPEN, foreground, Modifier.size(20.dp))
            Column(Modifier.weight(1f).padding(start = 10.dp, top = 6.dp, bottom = 6.dp)) {
                Text(title, color = foreground, style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, color = minorColor, style = MaterialTheme.typography.bodySmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (detail != null) Text(detail.label, Modifier.padding(start = 8.dp),
                color = foreground, style = MaterialTheme.typography.labelMedium)
        }
        if (controls.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                controls.forEach { action ->
                    TextButton(onClick = { invoke(action) }, modifier = Modifier.weight(1f)) {
                        Text(action.label, color = foreground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun GlanceIcon(icon: Icon, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.5.dp.toPx()
        when (icon) {
            Icon.CALENDAR -> {
                drawRect(color, Offset(w * .15f, h * .23f), Size(w * .7f, h * .65f), style = Stroke(stroke))
                drawLine(color, Offset(w * .15f, h * .42f), Offset(w * .85f, h * .42f), stroke)
                for (x in listOf(.32f, .68f)) drawLine(color, Offset(w * x, h * .12f), Offset(w * x, h * .33f), stroke)
            }
            Icon.MUSIC -> {
                drawCircle(color, w * .14f, Offset(w * .36f, h * .72f))
                drawLine(color, Offset(w * .5f, h * .72f), Offset(w * .5f, h * .2f), stroke)
                drawLine(color, Offset(w * .5f, h * .2f), Offset(w * .77f, h * .3f), stroke)
            }
            Icon.SUN -> {
                drawCircle(color, w * .23f, center, style = Stroke(stroke))
                for (i in 0..7) {
                    val angle = i * Math.PI / 4
                    val x = kotlin.math.cos(angle).toFloat()
                    val y = kotlin.math.sin(angle).toFloat()
                    drawLine(color, center + Offset(w * .32f * x, h * .32f * y),
                        center + Offset(w * .45f * x, h * .45f * y), stroke)
                }
            }
            Icon.CLOUD, Icon.RAIN, Icon.SNOW, Icon.STORM -> {
                val cloud = Path().apply {
                    moveTo(w * .16f, h * .63f)
                    cubicTo(w * .05f, h * .46f, w * .22f, h * .32f, w * .36f, h * .37f)
                    cubicTo(w * .48f, h * .12f, w * .73f, h * .19f, w * .77f, h * .41f)
                    cubicTo(w * .97f, h * .44f, w * .9f, h * .66f, w * .78f, h * .66f)
                    lineTo(w * .25f, h * .66f)
                    close()
                }
                drawPath(cloud, color, style = Stroke(stroke))
                if (icon != Icon.CLOUD) for (x in listOf(.37f, .63f)) {
                    drawLine(color, Offset(w * x, h * .75f), Offset(w * (x - .06f), h * .9f), stroke)
                }
            }
            else -> drawCircle(color, w * .31f, center, style = Stroke(stroke))
        }
    }
}

internal class WidgetPickerGlances(
    val providers: List<GlanceProvider>,
    val placements: List<GlancePlacement>,
    val onAdd: (GlanceProvider) -> Unit,
    val onRemove: (GlancePlacement) -> Unit,
    val onReorder: (GlancePlacement, Int) -> Unit,
    val onGetAddons: () -> Unit,
)

private val homeWidgetNames = mapOf(
    "io.github.alexanderwilhelmsenberg.modular.calendar" to "Agenda Calendar",
    "io.github.alexanderwilhelmsenberg.modular.weather" to "Weather Forecast",
    "modular.addon.notifications" to "Notifications & Media Now Playing",
)

internal fun LazyListScope.workspaceGlanceChoices(glances: WidgetPickerGlances, query: String): Boolean {
    val selected = glances.placements.map { it.provider.component }.toSet()
    fun matches(provider: GlanceProvider): Boolean = searchText(
        "${provider.label} ${provider.component.packageName} ${homeWidgetNames[provider.providerId].orEmpty()}"
    ).contains(query)
    val placements = glances.placements.filter { matches(it.provider) }
    val available = glances.providers.filter { it.component !in selected && matches(it) }
    val discoveredIds = glances.providers.mapTo(mutableSetOf(), GlanceProvider::providerId)
    val showInstall = homeWidgetNames.any { (id, names) -> id !in discoveredIds && searchText(names).contains(query) }

    if (placements.isNotEmpty()) {
        item(key = "glance-placed-heading") {
            Text("On this page", style = MaterialTheme.typography.titleSmall)
        }
        items(placements, key = { "placed:${it.provider.component.flattenToString()}" }) { placement ->
            val index = glances.placements.indexOf(placement)
            Text(placement.provider.label, style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = index > 0, onClick = { glances.onReorder(placement, -1) }) { Text("Move up") }
                TextButton(enabled = index < glances.placements.lastIndex,
                    onClick = { glances.onReorder(placement, 1) }) { Text("Move down") }
                TextButton(onClick = { glances.onRemove(placement) }) { Text("Remove") }
            }
        }
    }
    if (available.isNotEmpty() || showInstall) {
        item(key = "glance-available-heading") {
            Text("Modular widgets", style = MaterialTheme.typography.titleSmall)
        }
        items(available, key = { "add:${it.component.flattenToString()}" }) { provider ->
            TextButton(onClick = { glances.onAdd(provider) }, enabled = glances.placements.size < 4,
                modifier = Modifier.testTag("glance-add:${provider.providerId}")) {
                Text("Add ${provider.label}")
            }
        }
        if (showInstall) {
            item(key = "get-widget-addons") {
                TextButton(onClick = glances.onGetAddons) { Text("Get widget add-ons") }
            }
        }
    }
    return placements.isNotEmpty() || available.isNotEmpty() || showInstall
}
