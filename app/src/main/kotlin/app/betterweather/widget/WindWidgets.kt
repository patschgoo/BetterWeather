package app.betterweather.widget

import app.betterweather.settings.t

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
    Image(ImageProvider(WidgetArt.arrow(fromDeg, (size.value * density).roundToInt())), contentDescription = t("From %s", compass(fromDeg)),
        modifier = GlanceModifier.size(size))
}

/* ---------- 1 × 1: arrow, speed, gusts ---------- */
class WindCircleWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg, WidgetShape.CIRCLE)
        Frame(bg, f.sky, WidgetShape.CIRCLE, padding = 4.dp) {
            Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                val d = LocalSize.current.let { minOf(it.width, it.height) }
                // In the smallest circle only the speed fits; arrow and unit come back from about 64 dp.
                if (d >= 64.dp) SmallArrow(f.windFromNow, 16.dp)
                T(kmh(f.windNow), 20.sp, thin = true)
                // Inside a circle the line has about two thirds of the width.
                val room = d * 0.72f
                if (d >= 64.dp) FitT(listOfNotNull(f.gustNow?.let { "${Fmt.windUnit} · " + t("gust %s", kmh(it)) }, Fmt.windUnit), 8.sp, room, muted = true, minScale = 0.85f)
            }
        }
    }
}

/* ---------- 2 × 2: compass, speed, gusts, direction, next 12 hours ---------- */
class WindDialWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg)
        val size = LocalSize.current
        // The dial gives up room before the numbers do, so a small 2 × 2 still shows the speed.
        val dial = (size.width - 24.dp - 6.dp - 58.dp).coerceIn(44.dp, 78.dp)
        val room = size.width - 24.dp - 6.dp - dial
        Frame(bg, f.sky, WidgetShape.ROUNDED, padding = 12.dp) {
            Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    T(t("Wind"), 13.sp, FontWeight.Medium)
                    Spacer(GlanceModifier.defaultWeight())
                    val from = size.width - 24.dp - textWidth(LocalContext.current, t("Wind"), 13.sp, FontWeight.Medium) - 8.dp
                    f.windFromNow?.let { FitT(listOf(t("from %s", compass(it)), compass(it)), 11.sp, from, muted = true, modifier = GlanceModifier.padding(start = 6.dp)) }
                }
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Image(ImageProvider(WidgetArt.windDial((dial.value * density).roundToInt(), f.windFromNow, density)),
                        contentDescription = t("Compass"), modifier = GlanceModifier.size(dial))
                    Spacer(GlanceModifier.width(6.dp))
                    Column {
                        FitT(listOf(kmh(f.windNow)), 34.sp, room, thin = true, minScale = 0.7f)
                        FitT(listOf(Fmt.windUnit), 11.sp, room, muted = true)
                        f.gustNow?.let { FitT(listOf(t("gusts %s", kmh(it))), 11.sp, room, muted = true, minScale = 0.8f, twoLines = true, hideIfNone = true) }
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
                // The hours on the right only as many as fit next to the speed and gusts, with room between.
                val context = LocalContext.current
                val inner = LocalSize.current.width - 32.dp - 36.dp
                val gusts = listOfNotNull(f.gustNow?.let { t("gusts %s", kmh(it)) }, f.windFromNow?.let { t("from %s", compass(it)) })
                val line = fit(context, listOf(gusts.joinToString(" · "), gusts.firstOrNull() ?: ""), 11.sp, inner * 0.55f)
                val speedW = textWidth(context, kmh(f.windNow), 28.sp, thin = true) + textWidth(context, " ${Fmt.windUnit}", 12.sp)
                val leftW = maxOf(speedW, line?.let { textWidth(context, it.first, it.second) } ?: 0.dp)
                val stepW = textWidth(context, clock(f.hours.first().time, f), 9.sp) + 14.dp
                val steps = ((inner - leftW - 8.dp) / stepW).toInt().coerceIn(0, 4)
                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        T(kmh(f.windNow), 28.sp, thin = true)
                        T(" ${Fmt.windUnit}", 12.sp, muted = true)
                    }
                    if (line != null) T(line.first, line.second, muted = true)
                }
                Spacer(GlanceModifier.defaultWeight())
                f.windSteps().take(steps).forEach { h ->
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

