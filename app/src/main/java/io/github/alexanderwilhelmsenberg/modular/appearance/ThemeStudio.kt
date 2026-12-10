package io.github.alexanderwilhelmsenberg.modular.appearance

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import io.github.alexanderwilhelmsenberg.modular.apps.AppIconRepository
import io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ThemeShareFileProvider : FileProvider()

internal data class ThemeIconAccess(
    val overrides: Map<String, StudioIconOverride>,
    val edit: (LaunchableApp) -> Unit,
)

internal val LocalThemeIcons = compositionLocalOf<ThemeIconAccess?> { null }

@Composable
internal fun ThemeStudioHost(
    store: AppearanceSettingsStore,
    theme: AppearanceTheme,
    content: @Composable () -> Unit,
) {
    val studio by store.studio.collectAsState(ThemeStudioBackup())
    val overrides by store.iconOverrides.collectAsState(emptyMap())
    var target by remember { mutableStateOf<LaunchableApp?>(null) }
    val scope = rememberCoroutineScope()
    ModularStudioTheme(theme, studio.style) {
        CompositionLocalProvider(LocalThemeIcons provides ThemeIconAccess(overrides) { target = it }) {
            content()
            target?.let { app ->
                AppIconPicker(app, studio.style.iconPack, overrides[app.key.stableId], onDismiss = { target = null }) { choice ->
                    scope.launch {
                        if (store.setIconOverride(app.key, choice).isSuccess) target = null
                    }
                }
            }
        }
    }
}

@Composable
internal fun ThemeStudio(
    store: AppearanceSettingsStore,
    theme: AppearanceTheme,
    appearance: HomeAppearanceSettings,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val studio by store.studio.collectAsState(ThemeStudioBackup())
    val packs = rememberInstalledPacks()
    var draftDocument by rememberSaveable { mutableStateOf<String?>(null) }
    var presetId by rememberSaveable { mutableStateOf<String?>(null) }
    var presetName by rememberSaveable { mutableStateOf("My theme") }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val initial = ThemePreset("My theme", theme.id, studio.style, appearance.showAppIcons,
        appearance.background == HomeBackground.SYSTEM_WALLPAPER, appearance.wallpaperDimming)
    val draft = remember(draftDocument, initial) {
        draftDocument?.let { runCatching { ThemePresetCodec.decode(it) }.getOrNull() } ?: initial
    }
    fun edit(preset: ThemePreset) {
        draftDocument = ThemePresetCodec.encode(preset)
        message = null
    }
    fun runAction(error: String, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                message = error
            } finally {
                busy = false
            }
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runAction("Could not import this theme file") {
            val preset = withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openInputStream(uri)).use(ThemePresetCodec::read)
            }
            edit(preset)
            presetId = null
            presetName = preset.name
            message = "Review the preview and tap Apply to use this theme."
        }
    }
    val pack = packs.firstOrNull { it.ref == draft.style.iconPack }
    val packLabel = pack?.label ?: draft.style.iconPack?.let { "Unavailable · ${it.packageName}" } ?: "Native icons"
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("theme-studio"),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ThemeStudioPreview(draft)
        ChoiceRow("Base", AppearanceTheme.entries.map { it.label to it }, AppearanceTheme.fromId(draft.base).label) {
            edit(draft.copy(base = it.id))
        }
        ChoiceRow("Fixed accent", StudioAccent.entries.map { it.label to it }, draft.style.accent.label) {
            edit(draft.copy(style = draft.style.copy(accent = it)))
        }
        StudioSwitch("Wallpaper accent", draft.style.wallpaperAccent,
            enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            edit(draft.copy(style = draft.style.copy(wallpaperAccent = it)))
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) Text("Android uses your fixed accent on this device.",
            style = MaterialTheme.typography.bodySmall)
        ChoiceRow("Clock", StudioClock.entries.map { it.label to it }, draft.style.clock.label) {
            edit(draft.copy(style = draft.style.copy(clock = it)))
        }
        ChoiceRow("Text", StudioText.entries.map { it.label to it }, draft.style.text.label) {
            edit(draft.copy(style = draft.style.copy(text = it)))
        }
        ChoiceRow("Icon pack", listOf<Pair<String, IconPackRef?>>("Native icons" to null) + packs.map { it.label to it.ref }, packLabel) {
            edit(draft.copy(style = draft.style.copy(iconPack = it)))
        }
        StudioSwitch("Show app icons", draft.showAppIcons) { edit(draft.copy(showAppIcons = it)) }
        StudioSwitch("System wallpaper", draft.systemWallpaper) { edit(draft.copy(systemWallpaper = it)) }
        if (draft.systemWallpaper) {
            Text("Wallpaper dimming · ${draft.wallpaperDimming}%")
            Slider(draft.wallpaperDimming.toFloat(), { edit(draft.copy(wallpaperDimming = it.roundToInt())) }, valueRange = 0f..80f)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy, modifier = Modifier.testTag("theme-apply"), onClick = {
                runAction("Could not apply this theme") { store.applyPreset(draft).getOrThrow(); onClose() }
            }) { Text("Apply") }
            TextButton(enabled = !busy, onClick = onClose) { Text("Cancel") }
        }
        HorizontalDivider()
        Text("Presets", style = MaterialTheme.typography.titleLarge)
        if (studio.presets.isNotEmpty()) {
            ChoiceRow("Saved presets", studio.presets.map { it.preset.name to it },
                studio.presets.firstOrNull { it.id == presetId }?.preset?.name ?: "Choose preset") { selected ->
                edit(selected.preset)
                presetId = selected.id
                presetName = selected.preset.name
            }
        }
        OutlinedTextField(presetName, { presetName = it.take(MAX_PRESET_NAME).filterNot(Char::isISOControl) },
            modifier = Modifier.fillMaxWidth(), label = { Text("Preset name") }, singleLine = true)
        val namedPreset = draft.copy(name = presetName.trim())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = namedPreset.valid() && !busy, onClick = {
                runAction("Could not save this preset") {
                    val id = presetId ?: UUID.randomUUID().toString()
                    store.savePreset(namedPreset, id, replace = presetId != null).getOrThrow()
                    presetId = id
                    message = "Preset saved"
                }
            }) { Text("Save preset") }
            TextButton(enabled = !busy && presetId != null, onClick = {
                runAction("Could not duplicate this preset") {
                    val name = namedPreset.name.take(MAX_PRESET_NAME - 5).trimEnd() + " copy"
                    val id = UUID.randomUUID().toString()
                    store.savePreset(namedPreset.copy(name = name), id, replace = false).getOrThrow()
                    presetId = id
                    presetName = name
                    message = "Preset duplicated"
                }
            }) { Text("Duplicate") }
            if (presetId != null) TextButton(enabled = !busy, onClick = {
                runAction("Could not remove this preset") {
                    store.deletePreset(checkNotNull(presetId)).getOrThrow()
                    presetId = null
                    message = "Preset removed"
                }
            }) { Text("Remove") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = namedPreset.valid() && !busy, onClick = {
                runAction("Could not share this theme") { shareTheme(context, namedPreset) }
            }) { Text("Share") }
            TextButton(enabled = !busy, onClick = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                Text("Import")
            }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun ThemeStudioPreview(draft: ThemePreset) {
    val context = LocalContext.current
    val repo = remember(context) { AppIconRepository.shared(context) }
    val pack = draft.style.iconPack
    val revision by repo.invalidationVersion.collectAsState()
    val sampleIcons by produceState(emptyList<ImageBitmap>(), pack, revision, draft.showAppIcons) {
        value = emptyList()
        if (pack != null && draft.showAppIcons) value = withContext(Dispatchers.IO) {
            repo.iconPacks.names(pack).asSequence().take(12).mapNotNull { name ->
                runCatching {
                    repo.iconPacks.load(PackedIconRef(pack, name), 48)?.toBitmap(48, 48)?.asImageBitmap()
                }.getOrNull()
            }.take(2).toList()
        }
    }
    ModularStudioTheme(AppearanceTheme.fromId(draft.base), draft.style) {
        val colors = MaterialTheme.colorScheme
        val foreground = if (draft.systemWallpaper) Color.White else colors.onBackground
        val wallpaper = Color(0xFF273D57)
        val style = if (draft.systemWallpaper) {
            val dim = draft.wallpaperDimming / 100f
            Modifier.background(Brush.verticalGradient(listOf(wallpaper, Color(0xFF243849)))).background(Color.Black.copy(alpha = dim))
        } else Modifier.background(colors.background)
        Column(Modifier.fillMaxWidth().then(style).padding(16.dp).testTag("theme-preview"),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("9:41", style = studioClockStyle(draft.style.clock), color = foreground)
            Text("Wednesday, 9 December", color = foreground, style = MaterialTheme.typography.bodyMedium)
            listOf("Camera", "Maps").forEachIndexed { index, label ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (draft.showAppIcons) {
                        val icon = sampleIcons.getOrNull(index)
                        if (icon != null) Image(icon, null, Modifier.size(24.dp))
                        else Box(Modifier.size(24.dp).background(colors.primaryContainer, RoundedCornerShape(5.dp)),
                            contentAlignment = Alignment.Center) {
                            Text(label.take(1), style = MaterialTheme.typography.labelMedium, color = colors.onPrimaryContainer)
                        }
                    }
                    Text(label, color = foreground)
                }
            }
            Column(Modifier.fillMaxWidth().background(colors.surface).padding(12.dp)) {
                Text("Camera", color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
                Text("App info", color = colors.primary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun StudioSwitch(label: String, enabledValue: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(enabledValue, enabled = enabled, role = Role.Switch, onValueChange = change)
        .testTag("theme-toggle:${label.lowercase()}"),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(enabledValue, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun <T> ChoiceRow(label: String, values: List<Pair<String, T>>, selected: String, pick: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(0.4f))
        Box(Modifier.weight(0.6f), contentAlignment = Alignment.CenterEnd) {
            TextButton(onClick = { expanded = true }, enabled = values.isNotEmpty(),
                modifier = Modifier.semantics { contentDescription = "$label, $selected" }) {
                Text(selected, maxLines = 2)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                values.forEach { (name, value) -> DropdownMenuItem(text = { Text(name) }, onClick = { expanded = false; pick(value) }) }
            }
        }
    }
}

@Composable
private fun rememberInstalledPacks(): List<InstalledIconPack> {
    val context = LocalContext.current
    val repo = remember(context) { AppIconRepository.shared(context) }
    val revision by repo.invalidationVersion.collectAsState()
    val packs by produceState(emptyList<InstalledIconPack>(), repo, revision) {
        value = withContext(Dispatchers.IO) { repo.iconPacks.installed() }
    }
    return packs
}

@Composable
private fun AppIconPicker(app: LaunchableApp, currentPack: IconPackRef?, currentOverride: StudioIconOverride?,
    onDismiss: () -> Unit, onChoice: (StudioIconOverride?) -> Unit) {
    val context = LocalContext.current
    val repo = remember(context) { AppIconRepository.shared(context) }
    val packs = rememberInstalledPacks()
    val desiredPack = currentOverride?.icon?.pack ?: currentPack
    var selected by remember(app.key) { mutableStateOf<IconPackRef?>(null) }
    var query by remember(app.key) { mutableStateOf("") }
    val pack = packs.firstOrNull { it.ref == (selected ?: desiredPack) } ?: packs.firstOrNull()
    val revision by repo.invalidationVersion.collectAsState()
    val names by produceState(emptyList<String>(), pack?.ref, revision) {
        value = withContext(Dispatchers.IO) { pack?.let { repo.iconPacks.names(it.ref) }.orEmpty() }
    }
    val listed = remember(names, query) { names.asSequence().filter { it.contains(query.trim(), ignoreCase = true) }.take(100).toList() }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Icon for ${app.label}") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onChoice(null) }) { Text("Follow Theme Studio") }
            TextButton(onClick = { onChoice(StudioIconOverride(app.key.stableId)) }) { Text("Use native icon") }
            if (pack != null) {
                ChoiceRow("Pack", packs.map { it.label to it.ref }, pack.label) { selected = it; query = "" }
                OutlinedTextField(query, { query = it.take(128) }, label = { Text("Find icon") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 240.dp)) {
                    items(listed, key = { it }) { name ->
                        val icon = PackedIconRef(pack.ref, name)
                        val bitmap by produceState<ImageBitmap?>(null, icon, revision) {
                            value = withContext(Dispatchers.IO) {
                                runCatching { repo.iconPacks.load(icon, 48)?.toBitmap(48, 48)?.asImageBitmap() }.getOrNull()
                            }
                        }
                        TextButton(enabled = bitmap != null, onClick = { onChoice(StudioIconOverride(app.key.stableId, icon)) }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                bitmap?.let { Image(it, null, Modifier.size(24.dp)) }
                                Text(name)
                            }
                        }
                    }
                }
                if (listed.isEmpty()) Text("No matching icons")
            } else Text("Install a compatible icon pack to choose a different icon.")
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } })
}

private suspend fun shareTheme(context: Context, preset: ThemePreset) {
    val uri = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "theme-presets")
        check(folder.isDirectory || folder.mkdirs())
        val cutoff = System.currentTimeMillis() - 86_400_000L
        folder.listFiles()?.filter { it.name.endsWith(".modular-theme.json") && it.lastModified() < cutoff }?.forEach(File::delete)
        val file = File(folder, "${UUID.randomUUID()}.modular-theme.json")
        file.writeText(ThemePresetCodec.encode(preset))
        FileProvider.getUriForFile(context, "${context.packageName}.theme-presets", file)
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        clipData = ClipData.newRawUri(preset.name, uri)
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share theme preset"))
}
