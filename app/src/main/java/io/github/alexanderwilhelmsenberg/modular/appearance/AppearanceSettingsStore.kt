package io.github.alexanderwilhelmsenberg.modular.appearance

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.alexanderwilhelmsenberg.modular.apps.AppKey
import io.github.alexanderwilhelmsenberg.modular.backup.BackupAppearance
import io.github.alexanderwilhelmsenberg.modular.backup.BackupTheme
import io.github.alexanderwilhelmsenberg.modular.backup.BackupWriteGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.serialization.json.Json

/** Stable Core theme IDs. Unknown IDs resolve to a usable built-in theme. */
enum class AppearanceTheme(val id: String, val label: String) {
    LIGHT("light", "Light"),
    DARK("dark", "Dark"),
    AMOLED("amoled", "AMOLED"),
    ;

    companion object {
        fun fromId(id: String?): AppearanceTheme = entries.firstOrNull { it.id == id } ?: LIGHT
    }
}

enum class HomeBackground(val id: String, val label: String) {
    THEME("theme", "Theme"),
    SYSTEM_WALLPAPER("system_wallpaper", "System wallpaper"),
    ;

    companion object {
        fun fromId(id: String?): HomeBackground = entries.firstOrNull { it.id == id } ?: THEME
    }
}

const val DEFAULT_WALLPAPER_DIMMING = 35
const val MAX_WALLPAPER_DIMMING = 80

data class HomeAppearanceSettings(
    val background: HomeBackground = HomeBackground.THEME,
    val wallpaperDimming: Int = DEFAULT_WALLPAPER_DIMMING,
    val showAppIcons: Boolean = true,
)

fun clampWallpaperDimming(value: Int): Int = value.coerceIn(0, MAX_WALLPAPER_DIMMING)

private val Context.appearanceDataStore by preferencesDataStore(name = "appearance")
private val themeIdKey = stringPreferencesKey("theme_id")
private val homeBackgroundKey = stringPreferencesKey("home_background")
private val wallpaperDimmingKey = intPreferencesKey("wallpaper_dimming")
private val showAppIconsKey = booleanPreferencesKey("show_app_icons")
private val studioKey = stringPreferencesKey("theme_studio_v1")
private val iconOverridesKey = stringPreferencesKey("theme_icon_overrides_v1")

/** One DataStore per application process, even if activities are recreated. */
class AppearanceSettingsStore internal constructor(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.appearanceDataStore)
    private val mutableError = MutableStateFlow<String?>(null)
    private val lastGoodTheme = MutableStateFlow(AppearanceTheme.LIGHT)
    private val lastGoodSettings = MutableStateFlow(HomeAppearanceSettings())

    val error: StateFlow<String?> = mutableError

    val theme: Flow<AppearanceTheme> = dataStore.data
        .map { preferences ->
            mutableError.value = null
            AppearanceTheme.fromId(preferences[themeIdKey]).also { lastGoodTheme.value = it }
        }
        .retryWhen { failure, _ ->
            if (failure is CancellationException) return@retryWhen false
            mutableError.value = "Could not load appearance: ${failure.message ?: failure.javaClass.simpleName}"
            emit(lastGoodTheme.value)
            delay(1_000)
            true
        }

    val settings: Flow<HomeAppearanceSettings> = dataStore.data
        .map { preferences ->
            mutableError.value = null
            HomeAppearanceSettings(
                background = HomeBackground.fromId(preferences[homeBackgroundKey]),
                wallpaperDimming = clampWallpaperDimming(
                    preferences[wallpaperDimmingKey] ?: DEFAULT_WALLPAPER_DIMMING,
                ),
                showAppIcons = preferences[showAppIconsKey] ?: true,
            ).also { lastGoodSettings.value = it }
        }
        .retryWhen { failure, _ ->
            if (failure is CancellationException) return@retryWhen false
            mutableError.value = "Could not load appearance: ${failure.message ?: failure.javaClass.simpleName}"
            emit(lastGoodSettings.value)
            delay(1_000)
            true
        }

    val background: Flow<HomeBackground> = settings.map { it.background }
    val wallpaperDimming: Flow<Int> = settings.map { it.wallpaperDimming }
    val showAppIcons: Flow<Boolean> = settings.map { it.showAppIcons }
    internal val studio: Flow<ThemeStudioBackup> = dataStore.data.map { readStudio(it) }
        .retryWhen { failure, _ ->
            if (failure is CancellationException) return@retryWhen false
            delay(1_000)
            true
        }
    internal val iconOverrides: Flow<Map<String, StudioIconOverride>> = dataStore.data.map { preferences ->
        readIconOverrides(preferences).associateBy { it.appId }
    }.retryWhen { failure, _ ->
        if (failure is CancellationException) return@retryWhen false
        delay(1_000)
        true
    }

    internal suspend fun applyPreset(preset: ThemePreset): Result<Unit> = write {
        require(preset.valid()) { "Invalid theme preset" }
        it[themeIdKey] = preset.base
        it[homeBackgroundKey] = if (preset.systemWallpaper) HomeBackground.SYSTEM_WALLPAPER.id else HomeBackground.THEME.id
        it[wallpaperDimmingKey] = preset.wallpaperDimming
        it[showAppIconsKey] = preset.showAppIcons
        it[studioKey] = Json.encodeToString(readStudio(it).copy(style = preset.style))
    }

    internal suspend fun savePreset(preset: ThemePreset, id: String, replace: Boolean): Result<Unit> = write {
        require(preset.valid()) { "Invalid theme preset" }
        val studio = readStudio(it)
        require(studio.presets.any { saved -> saved.id == id } == replace) { "Preset list has changed" }
        val presets = if (!replace) studio.presets + SavedThemePreset(id, preset)
            else studio.presets.map { saved -> if (saved.id == id) saved.copy(preset = preset) else saved }
        val updated = studio.copy(presets = presets)
        require(updated.valid()) { "You can save up to $MAX_PRESETS presets" }
        it[studioKey] = Json.encodeToString(updated)
    }

    internal suspend fun deletePreset(id: String): Result<Unit> = write {
        val studio = readStudio(it)
        it[studioKey] = Json.encodeToString(studio.copy(presets = studio.presets.filterNot { saved -> saved.id == id }))
    }

    internal suspend fun setIconOverride(key: AppKey, choice: StudioIconOverride?): Result<Unit> = write {
        require(choice == null || choice.appId == key.stableId && choice.valid()) { "Invalid app icon" }
        val overrides = readIconOverrides(it).filterNot { override -> override.appId == key.stableId } + listOfNotNull(choice)
        require(overrides.size <= MAX_ICON_OVERRIDES) { "Too many app icon overrides" }
        it[iconOverridesKey] = Json.encodeToString(overrides)
    }

    private fun readStudio(preferences: Preferences): ThemeStudioBackup = preferences[studioKey]?.let { source ->
        runCatching { Json.decodeFromString<ThemeStudioBackup>(source).takeIf { it.valid() } }.getOrNull()
    } ?: ThemeStudioBackup()

    private fun readIconOverrides(preferences: Preferences): List<StudioIconOverride> = preferences[iconOverridesKey]?.let { source ->
        runCatching { Json.decodeFromString<List<StudioIconOverride>>(source) }.getOrNull()
            ?.take(MAX_ICON_OVERRIDES)?.filter { it.valid() }
    }.orEmpty()

    /** Useful for an initial render that matches the saved theme without a color flash. */
    suspend fun currentTheme(): AppearanceTheme = theme.first()

    suspend fun currentSettings(): HomeAppearanceSettings = settings.first()

    internal suspend fun readBackupAppearance(): BackupAppearance = dataStore.data.first().let {
        BackupAppearance(
            theme = BackupTheme.valueOf(AppearanceTheme.fromId(it[themeIdKey]).name),
            useSystemWallpaper = HomeBackground.fromId(it[homeBackgroundKey]) == HomeBackground.SYSTEM_WALLPAPER,
            wallpaperDimming = clampWallpaperDimming(it[wallpaperDimmingKey] ?: DEFAULT_WALLPAPER_DIMMING),
            showAppIcons = it[showAppIconsKey] ?: true,
            themeStudio = readStudio(it).takeUnless { studio -> studio == ThemeStudioBackup() },
        )
    }

    internal suspend fun replaceBackupAppearance(value: BackupAppearance) {
        dataStore.edit {
            it[themeIdKey] = AppearanceTheme.valueOf(value.theme.name).id
            it[homeBackgroundKey] = if (value.useSystemWallpaper) HomeBackground.SYSTEM_WALLPAPER.id else HomeBackground.THEME.id
            it[wallpaperDimmingKey] = clampWallpaperDimming(value.wallpaperDimming)
            it[showAppIconsKey] = value.showAppIcons
            val studio = value.themeStudio
            if (studio == null) it.remove(studioKey)
            else {
                require(studio.valid()) { "Invalid restored Theme Studio settings" }
                it[studioKey] = Json.encodeToString(studio)
            }
        }
        mutableError.value = null
    }


    /** A failed write leaves the previous selected theme intact and reports the failure. */
    suspend fun setTheme(theme: AppearanceTheme): Result<Unit> = write {
        it[themeIdKey] = theme.id
    }

    suspend fun setBackground(background: HomeBackground): Result<Unit> = write {
        it[homeBackgroundKey] = background.id
    }

    suspend fun setWallpaperDimming(percent: Int): Result<Unit> = write {
        it[wallpaperDimmingKey] = clampWallpaperDimming(percent)
    }

    suspend fun setShowAppIcons(show: Boolean): Result<Unit> = write {
        it[showAppIconsKey] = show
    }

    private suspend fun write(update: (MutablePreferences) -> Unit): Result<Unit> = try {
        BackupWriteGate.userWrite { dataStore.edit { preferences -> update(preferences) } }
        mutableError.value = null
        Result.success(Unit)
    } catch (failure: Exception) {
        if (failure is CancellationException) throw failure
        mutableError.value = "Could not save appearance: ${failure.message ?: failure.javaClass.simpleName}"
        Result.failure(failure)
    }
}
