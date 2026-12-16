package app.betterweather.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext

/**
 * The look the user can choose. Accent colours always come from the wallpaper
 * (Material You) on Android 12 and newer; the choice sets the background tones.
 */
enum class ThemeChoice {
    /** Light or dark grey, following the phone's dark mode setting. */
    SYSTEM,
    LIGHT,
    /** Light, but with a less bright, warmer white. */
    SOFT_LIGHT,
    DARK_GREY,
    BLACK,
    NAVY;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT, SOFT_LIGHT -> false
        DARK_GREY, BLACK, NAVY -> true
    }
}

// Fallback palette for phones before Android 12 (no wallpaper colours): a calm teal.
private val FallbackLight = lightColorScheme(
    primary = Color(0xFF006A63), onPrimary = Color.White,
    primaryContainer = Color(0xFF9EF2E6), onPrimaryContainer = Color(0xFF00201D),
    secondaryContainer = Color(0xFFCCE8E3), onSecondaryContainer = Color(0xFF051F1C),
    background = Color(0xFFF4FBF9), onBackground = Color(0xFF161D1C),
    surface = Color(0xFFF4FBF9), onSurface = Color(0xFF161D1C),
    surfaceVariant = Color(0xFFDAE5E2), onSurfaceVariant = Color(0xFF3F4947),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEEF5F3),
    surfaceContainer = Color(0xFFE9EFED), surfaceContainerHigh = Color(0xFFE3EAE8),
    outline = Color(0xFF6F7977), outlineVariant = Color(0xFFBEC9C6),
)
private val FallbackDark = darkColorScheme(
    primary = Color(0xFF82D5CB), onPrimary = Color(0xFF003733),
    primaryContainer = Color(0xFF005049), onPrimaryContainer = Color(0xFF9EF2E6),
    secondaryContainer = Color(0xFF334B47), onSecondaryContainer = Color(0xFFCCE8E3),
    background = Color(0xFF0E1514), onBackground = Color(0xFFDDE4E2),
    surface = Color(0xFF0E1514), onSurface = Color(0xFFDDE4E2),
    surfaceVariant = Color(0xFF3F4947), onSurfaceVariant = Color(0xFFBEC9C6),
    surfaceContainerLowest = Color(0xFF090F0F), surfaceContainerLow = Color(0xFF161D1C),
    surfaceContainer = Color(0xFF1A2120), surfaceContainerHigh = Color(0xFF252B2A),
    outline = Color(0xFF899390), outlineVariant = Color(0xFF3F4947),
)

/** Light scheme with a softer, warmer white for every surface. */
private fun ColorScheme.softened(): ColorScheme = copy(
    background = Color(0xFFECEBE6), surface = Color(0xFFECEBE6),
    surfaceContainerLowest = Color(0xFFF4F3EF), surfaceContainerLow = Color(0xFFE7E6E1),
    surfaceContainer = Color(0xFFE2E1DB), surfaceContainerHigh = Color(0xFFDCDBD5),
    onBackground = Color(0xFF22221F), onSurface = Color(0xFF22221F),
)

/** True black for OLED screens; cards stay just above black so they remain visible. */
private fun ColorScheme.black(): ColorScheme = copy(
    background = Color.Black, surface = Color.Black,
    surfaceContainerLowest = Color(0xFF121212), surfaceContainerLow = Color(0xFF0B0B0B),
    surfaceContainer = Color(0xFF0B0B0B), surfaceContainerHigh = Color(0xFF1E1E1E),
    onBackground = Color(0xFFF1F1F1), onSurface = Color(0xFFF1F1F1),
)

/** Night navy surfaces, lifted so the app is not near-black. */
private fun ColorScheme.navy(): ColorScheme = copy(
    background = Color(0xFF1C2D45), surface = Color(0xFF1C2D45),
    surfaceContainerLowest = Color(0xFF223450), surfaceContainerLow = Color(0xFF253956),
    surfaceContainer = Color(0xFF283C59), surfaceContainerHigh = Color(0xFF33496A),
    surfaceContainerHighest = Color(0xFF3D5477), surfaceVariant = Color(0xFF3D5477),
    onBackground = Color(0xFFE8EFFB), onSurface = Color(0xFFE8EFFB),
    onSurfaceVariant = Color(0xFFB8C6DC), outlineVariant = Color(0xFF4A6189),
)

/**
 * Dark grey (and System at night): a medium dark grey instead of Android's near-black, with cards a
 * step lighter. Built from the scheme's own tones, so the wallpaper's tint stays.
 */
internal fun ColorScheme.lifted(): ColorScheme {
    fun up(c: Color, f: Float) = lerp(c, onSurface, f)
    val bg = surfaceContainerHigh
    val card = surfaceContainerHighest
    return copy(
        background = bg, surface = bg, surfaceDim = bg,
        surfaceContainerLowest = surfaceContainer, surfaceContainerLow = card,
        surfaceContainer = card, surfaceContainerHigh = up(card, .07f),
        surfaceContainerHighest = up(card, .13f), surfaceBright = up(card, .16f),
        surfaceVariant = up(surfaceVariant, .06f), outlineVariant = up(outlineVariant, .1f),
    )
}

@Composable
fun BetterWeatherTheme(choice: ThemeChoice = ThemeChoice.SYSTEM, content: @Composable () -> Unit) {
    val dark = choice.isDark(isSystemInDarkTheme())
    val context = LocalContext.current
    val dynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val base = when {
        dynamic && dark -> dynamicDarkColorScheme(context)
        dynamic -> dynamicLightColorScheme(context)
        dark -> FallbackDark
        else -> FallbackLight
    }
    val scheme = when (choice) {
        ThemeChoice.SOFT_LIGHT -> base.softened()
        ThemeChoice.BLACK -> base.black()
        ThemeChoice.NAVY -> base.navy()
        else -> if (dark) base.lifted() else base
    }
    CompositionLocalProviderSourceColors(dark) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
