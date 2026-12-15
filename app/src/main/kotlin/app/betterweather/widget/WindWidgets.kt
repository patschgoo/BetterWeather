package app.betterweather.widget

import app.betterweather.settings.Fmt

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import kotlin.math.roundToInt

/* Wind widgets: median wind and gusts of all sources, direction as the average wind vector. */

private val density: Float @Composable get() = LocalContext.current.resources.displayMetrics.density

private fun kmh(v: Double?) = Fmt.windFromKmh(v)

/** Every third hour after now, for the "next hours" rows. */
private fun WidgetForecast.windSteps() = listOf(3, 6, 9, 12).mapNotNull { hours.getOrNull(it) }

@Composable
private fun SmallArrow(fromDeg: Double?, size: androidx.compose.ui.unit.Dp) {
    if (fromDeg == null) return
    Image(ImageProvider(WidgetArt.arrow(fromDeg, (size.value * density).roundToInt())), contentDescription = "From ${compass(fromDeg)}",
        modifier = GlanceModifier.size(size))
}

/* ---------- 1 × 1: arrow, speed, gusts ---------- */
class WindCircleWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg, WidgetShape.CIRCLE)
        Frame(bg, f.sky, WidgetShape.CIRCLE, padding = 4.dp) {
            Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                SmallArrow(f.windFromNow, 16.dp)
                T(kmh(f.windNow), 20.sp, thin = true)
                T(f.gustNow?.let { "${Fmt.windUnit} · gust ${kmh(it)}" } ?: Fmt.windUnit, 8.sp, muted = true)
            }
        }
    }
}

/* ---------- 2 × 2: compass, speed, gusts, direction, next 12 hours ---------- */
class WindDialWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg)
        val dial = 78.dp
        Frame(bg, f.sky, WidgetShape.ROUNDED, padding = 12.dp) {
            Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    T("Wind", 13.sp, FontWeight.Medium)
                    Spacer(GlanceModifier.defaultWeight())
                    f.windFromNow?.let { T("from ${compass(it)}", 11.sp, muted = true) }
                }
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Image(ImageProvider(WidgetArt.windDial((dial.value * density).roundToInt(), f.windFromNow, density)),
                        contentDescription = "Compass", modifier = GlanceModifier.size(dial))
                    Spacer(GlanceModifier.width(6.dp))
                    Column {
                        T(kmh(f.windNow), 34.sp, thin = true)
                        T(Fmt.windUnit, 11.sp, muted = true)
                        f.gustNow?.let { T("gusts ${kmh(it)}", 11.sp, muted = true) }
                    }
                }
                Spacer(GlanceModifier.defaultWeight())
                Row(GlanceModifier.fillMaxWidth()) {
                    f.windSteps().forEach { h ->
                        Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                            SmallArrow(h.windFromDeg, 13.dp)
                            T(kmh(h.windKmh), 11.sp)
                            T(clock(h.time, f), 9.sp, muted = true)
                        }
                    }
                }
            }
        }
    }
}

/* ---------- 4 × 1: now, then every 3 hours ---------- */
class WindStripWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg, WidgetShape.PILL)
        Frame(bg, f.sky, WidgetShape.ROUNDED, padding = 0.dp) {
            Row(GlanceModifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallArrow(f.windFromNow, 28.dp)
                Spacer(GlanceModifier.width(8.dp))
                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        T(kmh(f.windNow), 28.sp, thin = true)
                        T(" ${Fmt.windUnit}", 12.sp, muted = true)
                    }
                    T(listOfNotNull(f.gustNow?.let { "gusts ${kmh(it)}" }, f.windFromNow?.let { "from ${compass(it)}" }).joinToString(" · "), 11.sp, muted = true)
                }
                Spacer(GlanceModifier.defaultWeight())
                f.windSteps().forEach { h ->
                    Column(GlanceModifier.padding(start = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        SmallArrow(h.windFromDeg, 14.dp)
                        T(kmh(h.windKmh), 12.sp)
                        T(clock(h.time, f), 9.sp, muted = true)
                    }
                }
            }
        }
    }
}

class WindCircleWidgetReceiver : BetterWeatherReceiver() { override val glanceAppWidget = WindCircleWidget() }
class WindDialWidgetReceiver : BetterWeatherReceiver() { override val glanceAppWidget = WindDialWidget() }
class WindStripWidgetReceiver : BetterWeatherReceiver() { override val glanceAppWidget = WindStripWidget() }
