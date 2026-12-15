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

/** Night navy surfaces. */
private fun ColorScheme.navy(): ColorScheme = copy(
    background = Color(0xFF0B1626), surface = Color(0xFF0B1626),
    surfaceContainerLowest = Color(0xFF13233A), surfaceContainerLow = Color(0xFF10203A),
    surfaceContainer = Color(0xFF10203A), surfaceContainerHigh = Color(0xFF1B2F4B),
    onBackground = Color(0xFFE3ECFA), onSurface = Color(0xFFE3ECFA),
    onSurfaceVariant = Color(0xFFA8B8D0), outlineVariant = Color(0xFF2D4363),
)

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
        else -> base
    }
    CompositionLocalProviderSourceColors(dark) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
