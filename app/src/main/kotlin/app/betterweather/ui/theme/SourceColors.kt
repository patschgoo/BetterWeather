package app.betterweather.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * One fixed colour per source, the same in every chart. Each has a light-mode and a
 * brighter dark-mode tone so lines keep their contrast on dark backgrounds.
 */
object SourceColors {
    private data class Pair(val light: Color, val dark: Color, val short: String)

    private val known = mapOf(
        "open-meteo:ecmwf_ifs025" to Pair(Color(0xFF1F6FD1), Color(0xFF6EA8FF), "ECMWF"),
        "open-meteo:gfs_seamless" to Pair(Color(0xFFE0582B), Color(0xFFFF8A5C), "GFS"),
        "open-meteo:icon_seamless" to Pair(Color(0xFF13976B), Color(0xFF3FD19B), "ICON"),
        "open-meteo:meteofrance_seamless" to Pair(Color(0xFFC04D9E), Color(0xFFF08AD0), "Météo-Fr."),
        "open-meteo:ukmo_seamless" to Pair(Color(0xFFD99A06), Color(0xFFFFC53D), "UKMO"),
        "open-meteo:gem_seamless" to Pair(Color(0xFF3FB0E0), Color(0xFF7FD3F7), "GEM"),
        "open-meteo:jma_seamless" to Pair(Color(0xFF8A6A3C), Color(0xFFC9A36E), "JMA"),
        "met-norway" to Pair(Color(0xFF7A5AF5), Color(0xFFA993FF), "MET Norway"),
        "bright-sky" to Pair(Color(0xFFD0363F), Color(0xFFFF6B72), "DWD"),
    )
    private val fallback = listOf(Color(0xFF5C6BC0), Color(0xFF8D6E63), Color(0xFF26A69A), Color(0xFF78909C))

    fun color(sourceId: String, dark: Boolean): Color =
        known[sourceId]?.let { if (dark) it.dark else it.light }
            ?: fallback[(sourceId.hashCode() and 0x7fffffff) % fallback.size]

    /** Short name for chips and chart rows. */
    fun shortName(sourceId: String, label: String): String = known[sourceId]?.short ?: label

    /** Order sources appear in: the known order, unknown ones last. */
    fun order(sourceId: String): Int = known.keys.indexOf(sourceId).let { if (it < 0) Int.MAX_VALUE else it }
}

/** Whether the current theme is dark, for picking source colour tones. */
val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
internal fun CompositionLocalProviderSourceColors(dark: Boolean, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalDarkTheme provides dark, content = content)
