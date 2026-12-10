package io.github.alexanderwilhelmsenberg.modular.appearance

import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal enum class StudioAccent(val label: String) { CLASSIC("Modular blue"), MINT("Mint"), VIOLET("Violet"), AMBER("Amber") }

@Serializable
internal enum class StudioClock(val label: String) { CLASSIC("Classic"), COMPACT("Compact"), MONOSPACE("Monospace") }

@Serializable
internal enum class StudioText(val label: String) { SYSTEM("System"), SERIF("Serif"), MONOSPACE("Monospace") }

/** An installed pack is identified by its package and current signing certificates. */
@Serializable
internal data class IconPackRef(val packageName: String, val signingDigests: List<String>) {
    fun valid(): Boolean = packageName.length in 3..255 && packagePattern.matches(packageName) &&
        signingDigests.size in 1..8 && signingDigests == signingDigests.distinct().sorted() &&
        signingDigests.all(digestPattern::matches)
}

@Serializable
internal data class PackedIconRef(val pack: IconPackRef, val drawableName: String) {
    fun valid(): Boolean = pack.valid() && iconResourcePattern.matches(drawableName)
}

/** A null resource selects the app's native icon. An absent override follows the active pack. */
@Serializable
internal data class StudioIconOverride(val appId: String, val icon: PackedIconRef? = null) {
    fun valid(): Boolean = appId.length in 5..800 && appId.none(Char::isISOControl) &&
        appId.substringBefore(':').toLongOrNull()?.let { it >= 0 } == true &&
        '/' in appId.substringAfter(':') && icon?.valid() != false
}

@Serializable
internal data class ThemeStyle(
    val accent: StudioAccent = StudioAccent.CLASSIC,
    val wallpaperAccent: Boolean = false,
    val clock: StudioClock = StudioClock.CLASSIC,
    val text: StudioText = StudioText.SYSTEM,
    val iconPack: IconPackRef? = null,
) {
    fun valid(): Boolean = iconPack?.valid() != false
}

@Serializable
internal data class ThemePreset(
    val name: String,
    val base: String,
    val style: ThemeStyle = ThemeStyle(),
    val showAppIcons: Boolean = true,
    val systemWallpaper: Boolean = false,
    val wallpaperDimming: Int = DEFAULT_WALLPAPER_DIMMING,
) {
    fun valid(): Boolean = name == name.trim() && name.isNotBlank() && name.length <= MAX_PRESET_NAME &&
        name.none(Char::isISOControl) && AppearanceTheme.entries.any { it.id == base } && style.valid() &&
        wallpaperDimming in 0..MAX_WALLPAPER_DIMMING
}

@Serializable
internal data class SavedThemePreset(val id: String, val preset: ThemePreset)

/** Only appearance tokens, device-independent pack references and data-only presets are backed up. */
@Serializable
internal data class ThemeStudioBackup(
    val style: ThemeStyle = ThemeStyle(),
    val presets: List<SavedThemePreset> = emptyList(),
) {
    fun valid(): Boolean = style.valid() && presets.size <= MAX_PRESETS &&
        presets.distinctBy { it.id }.size == presets.size && presets.all {
            presetIdPattern.matches(it.id) && it.preset.valid()
        }
}

@Serializable
private data class ThemePresetDocument(
    val format: String,
    val version: Int,
    val preset: ThemePreset,
)

internal object ThemePresetCodec {
    private const val FORMAT = "modular-theme"
    private const val VERSION = 1
    private const val MAX_BYTES = 16 * 1024
    private val json = Json { encodeDefaults = true }

    fun encode(preset: ThemePreset): String {
        require(preset.valid()) { "Invalid theme preset" }
        return json.encodeToString(ThemePresetDocument(FORMAT, VERSION, preset))
    }

    fun read(input: InputStream): ThemePreset {
        val buffer = ByteArray(4_096)
        val data = ByteArrayOutputStream()
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            require(count <= MAX_BYTES - data.size()) { "Theme file is too large" }
            data.write(buffer, 0, count)
        }
        val bytes = data.toByteArray()
        require(bytes.size in 1..MAX_BYTES) { "Theme file is empty or too large" }
        return decode(bytes.decodeToString(throwOnInvalidSequence = true))
    }

    fun decode(text: String): ThemePreset {
        require(text.encodeToByteArray().size in 1..MAX_BYTES) { "Theme file is empty or too large" }
        requireShallowJson(text)
        val document = json.decodeFromString<ThemePresetDocument>(text)
        require(document.format == FORMAT && document.version == VERSION && document.preset.valid()) {
            "Unsupported or invalid theme preset"
        }
        return document.preset
    }

    private fun requireShallowJson(text: String) {
        var depth = 0
        var quoted = false
        var escaped = false
        for (character in text) {
            if (quoted) {
                if (escaped) escaped = false
                else if (character == '\\') escaped = true
                else if (character == '"') quoted = false
            } else when (character) {
                '"' -> quoted = true
                '[', '{' -> require(++depth <= 8) { "Theme file is nested too deeply" }
                ']', '}' -> require(--depth >= 0) { "Invalid theme file" }
            }
        }
        require(depth == 0 && !quoted) { "Invalid theme file" }
    }
}

internal const val MAX_PRESET_NAME = 60
internal const val MAX_PRESETS = 24
internal const val MAX_ICON_OVERRIDES = 2_000
internal val iconResourcePattern = Regex("[a-zA-Z_][a-zA-Z0-9_]{0,127}")
private val packagePattern = Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+")
private val digestPattern = Regex("[0-9a-f]{64}")
private val presetIdPattern = Regex("[0-9a-f-]{36}")
