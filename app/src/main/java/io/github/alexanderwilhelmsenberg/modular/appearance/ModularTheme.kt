package io.github.alexanderwilhelmsenberg.modular.appearance

import android.app.Activity
import android.app.WallpaperManager
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.view.WindowManager
import android.graphics.Color as AndroidColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat

private val lightColors = lightColorScheme(
    primary = Color(0xFF175EA8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7E9FF),
    onPrimaryContainer = Color(0xFF00315D),
    background = Color(0xFFFAFAFC),
    onBackground = Color(0xFF1A1B1E),
    surface = Color.White,
    onSurface = Color(0xFF1A1B1E),
    surfaceVariant = Color(0xFFE8EAEE),
    onSurfaceVariant = Color(0xFF44474D),
    outline = Color(0xFF747780),
)

private val darkColors = darkColorScheme(
    primary = Color(0xFFA5CAFF),
    onPrimary = Color(0xFF00315D),
    primaryContainer = Color(0xFF004884),
    onPrimaryContainer = Color(0xFFD7E9FF),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE3E5EB),
    surface = Color(0xFF181B21),
    onSurface = Color(0xFFE3E5EB),
    surfaceVariant = Color(0xFF414750),
    onSurfaceVariant = Color(0xFFC1C6D0),
    outline = Color(0xFF8B919B),
)

private val amoledColors = darkColors.copy(
    primary = Color(0xFFB3D4FF),
    onPrimary = Color(0xFF002D55),
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color.Black,
    onSurfaceVariant = Color(0xFFD1D6DE),
    surfaceDim = Color.Black,
    surfaceBright = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color.Black,
    surfaceContainer = Color.Black,
    surfaceContainerHigh = Color.Black,
    surfaceContainerHighest = Color.Black,
    surfaceTint = Color.Transparent,
    outline = Color(0xFF9FA8B4),
    outlineVariant = Color(0xFF5B616B),
)

@Composable
fun ModularTheme(theme: AppearanceTheme, content: @Composable () -> Unit) =
    ModularStudioTheme(theme, ThemeStyle(), content)

internal val LocalThemeStyle = compositionLocalOf { ThemeStyle() }

@Composable
internal fun ModularStudioTheme(theme: AppearanceTheme, style: ThemeStyle, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val colors = remember(theme, style, configuration) {
        val base = when (theme) {
            AppearanceTheme.LIGHT -> lightColors
            AppearanceTheme.DARK -> darkColors
            AppearanceTheme.AMOLED -> amoledColors
        }
        val fixed = fixedStudioColors(base, theme == AppearanceTheme.LIGHT, style.accent)
        if (style.wallpaperAccent && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            runCatching {
                val dynamic = if (theme == AppearanceTheme.LIGHT) dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)
                fixed.withStudioAccent(dynamic.primary, dynamic.primaryContainer)
            }.getOrDefault(fixed)
        } else fixed
    }
    val typography = remember(style.text) { studioTypography(style.text) }
    MaterialTheme(
        colorScheme = colors,
        typography = typography,
    ) {
        // Flat settings rows no longer inherit their default ink from a Card.
        // Surfaces can still override this with their own on-surface color.
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            LocalThemeStyle provides style,
        ) {
            content()
        }
    }
}

private fun fixedStudioColors(base: ColorScheme, light: Boolean, accent: StudioAccent): ColorScheme {
    val shades = when (accent) {
        StudioAccent.CLASSIC -> return base
        StudioAccent.MINT -> if (light) Color(0xFF00654F) to Color(0xFFBBF1D8)
            else Color(0xFF91D6B9) to Color(0xFF174F3D)
        StudioAccent.VIOLET -> if (light) Color(0xFF624298) to Color(0xFFECE0FF)
            else Color(0xFFDCC1FF) to Color(0xFF4F3574)
        StudioAccent.AMBER -> if (light) Color(0xFF755300) to Color(0xFFFFE4A5)
            else Color(0xFFF2CB69) to Color(0xFF604600)
    }
    return base.withStudioAccent(shades.first, shades.second)
}

private fun ColorScheme.withStudioAccent(accent: Color, container: Color): ColorScheme {
    if (contrast(accent, background) < 4.5f || contrast(accent, surface) < 4.5f) return this
    return copy(
        primary = accent, onPrimary = accessibleInk(accent), primaryContainer = container,
        onPrimaryContainer = accessibleInk(container), secondaryContainer = container,
        onSecondaryContainer = accessibleInk(container), inversePrimary = primary,
    )
}

private fun accessibleInk(background: Color): Color =
    if (contrast(Color.Black, background) >= contrast(Color.White, background)) Color.Black else Color.White

private fun contrast(first: Color, second: Color): Float {
    val a = first.luminance()
    val b = second.luminance()
    return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
}

private fun studioTypography(text: StudioText): Typography {
    val base = Typography()
    val family = when (text) {
        StudioText.SYSTEM -> return base
        StudioText.SERIF -> FontFamily.Serif
        StudioText.MONOSPACE -> FontFamily.Monospace
    }
    fun TextStyle.useFamily() = copy(fontFamily = family)
    return base.copy(
        displayLarge = base.displayLarge.useFamily(), displayMedium = base.displayMedium.useFamily(),
        displaySmall = base.displaySmall.useFamily(), headlineLarge = base.headlineLarge.useFamily(),
        headlineMedium = base.headlineMedium.useFamily(), headlineSmall = base.headlineSmall.useFamily(),
        titleLarge = base.titleLarge.useFamily(), titleMedium = base.titleMedium.useFamily(),
        titleSmall = base.titleSmall.useFamily(), bodyLarge = base.bodyLarge.useFamily(),
        bodyMedium = base.bodyMedium.useFamily(), bodySmall = base.bodySmall.useFamily(),
        labelLarge = base.labelLarge.useFamily(), labelMedium = base.labelMedium.useFamily(),
        labelSmall = base.labelSmall.useFamily(),
    )
}

@Composable
internal fun studioClockStyle(clock: StudioClock): TextStyle {
    val style = LocalTextStyle.current
    return when (clock) {
        StudioClock.CLASSIC -> style.copy(fontSize = 50.sp, lineHeight = 58.sp, fontWeight = FontWeight.Light)
        StudioClock.COMPACT -> style.copy(fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.Medium)
        StudioClock.MONOSPACE -> style.copy(fontSize = 44.sp, lineHeight = 52.sp,
            fontWeight = FontWeight.Normal, fontFamily = FontFamily.Monospace)
    }
}

/** Align edge-to-edge bars with the selected Compose surfaces on API 29–36. */
fun applySystemBarAppearance(activity: Activity, theme: AppearanceTheme) {
    val window = activity.window
    WindowCompat.setDecorFitsSystemWindows(window, false)
    window.statusBarColor = AndroidColor.TRANSPARENT
    window.navigationBarColor = AndroidColor.TRANSPARENT
    window.isStatusBarContrastEnforced = false
    window.isNavigationBarContrastEnforced = false
    window.decorView.setBackgroundColor(
        if (theme == AppearanceTheme.AMOLED) AndroidColor.BLACK
        else if (theme == AppearanceTheme.DARK) AndroidColor.rgb(17, 19, 24)
        else AndroidColor.rgb(250, 250, 252),
    )
    WindowInsetsControllerCompat(window, window.decorView).apply {
        isAppearanceLightStatusBars = theme == AppearanceTheme.LIGHT
        isAppearanceLightNavigationBars = theme == AppearanceTheme.LIGHT
    }
}

/** Returns whether wallpaper can actually be shown for this Home frame. */
fun applyHomeWindowAppearance(
    activity: Activity,
    theme: AppearanceTheme,
    wallpaperRequested: Boolean,
    homeVisible: Boolean,
): Boolean {
    val window = activity.window
    val useWallpaper = wallpaperRequested && homeVisible && runCatching {
        WallpaperManager.getInstance(activity).isWallpaperSupported
    }.getOrDefault(false)

    applySystemBarAppearance(activity, theme)
    if (useWallpaper) {
        // Transparent drawing requires an alpha-capable window surface. Otherwise
        // HWUI may preserve opaque-buffer pixels from scrolling or from Settings.
        window.setFormat(PixelFormat.TRANSLUCENT)
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
        window.decorView.setBackgroundColor(AndroidColor.TRANSPARENT)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    } else {
        window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        window.setFormat(PixelFormat.OPAQUE)
        val color = when (theme) {
            AppearanceTheme.LIGHT -> AndroidColor.rgb(250, 250, 252)
            AppearanceTheme.DARK -> AndroidColor.rgb(17, 19, 24)
            AppearanceTheme.AMOLED -> AndroidColor.BLACK
        }
        window.setBackgroundDrawable(ColorDrawable(color))
        window.decorView.setBackgroundColor(color)
    }
    return useWallpaper
}
