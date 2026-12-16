package app.betterweather.widget

import app.betterweather.settings.t

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import kotlin.math.roundToInt

/* Radar widgets: a picture of the area refreshed every 15 minutes; tapping opens the app. */

abstract class RadarWidget : BetterWeatherWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val loadedAt = WidgetData.version.value
        val load = suspend { WidgetData.load(context) to RadarPictures.load(context) }
        val first = load()
        provideContent {
            val (forecast, pictures) = rememberFresh(first, loadedAt, load)
            val bg = WidgetBackground.of(currentState<Preferences>()[WidgetBackground.PREF])
            Radar(forecast, pictures, bg)
        }
    }

    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) = Radar(f, RadarPictures.override, bg)

    @Composable abstract fun Radar(f: WidgetForecast?, p: RadarPictures?, bg: WidgetBackground)
}

private val dark = Color(0xFF1C2026)
private val shade = Color(0x9E0E121E)

@Composable
private fun Picture(bitmap: android.graphics.Bitmap?, description: String, modifier: GlanceModifier) {
    if (bitmap == null) {
        Box(modifier.background(dark), contentAlignment = Alignment.Center) { T(t("Radar loading…"), 11.sp, muted = true) }
    } else {
        Image(ImageProvider(bitmap), contentDescription = description, contentScale = ContentScale.Crop, modifier = modifier)
    }
}

@Composable
private fun Label(text: String, size: androidx.compose.ui.unit.TextUnit = 11.sp) = Label(listOf(text), size)

/** A label on the radar picture: the first of [options] that fits [width] (the whole label, padding included). */
@Composable
private fun Label(options: List<String>, size: androidx.compose.ui.unit.TextUnit = 11.sp, width: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Infinity) {
    Box(GlanceModifier.background(shade).cornerRadius(9.dp).padding(horizontal = 7.dp, vertical = 3.dp)) { FitT(options, size, width - 14.dp) }
}

/* ---------- 2 × 2: the radar now, with when rain starts ---------- */
class RadarSmallWidget : RadarWidget() {
    @Composable override fun Radar(f: WidgetForecast?, p: RadarPictures?, bg: WidgetBackground) {
        if (f == null) return Empty(bg)
        Frame(bg, f.sky, WidgetShape.ROUNDED, padding = if (bg == WidgetBackground.CLEAR) 0.dp else 6.dp) {
            Box(GlanceModifier.fillMaxSize()) {
                Picture(p?.now, t("Rain radar around %s", f.place), GlanceModifier.fillMaxSize().cornerRadius(20.dp))
                Column(GlanceModifier.fillMaxSize().padding(8.dp)) {
                    Label("${f.place} · ${p?.nowTime?.let { clock(it, f) } ?: "–"}")
                    Spacer(GlanceModifier.defaultWeight())
                    Label(rainOptions(f).map { if (it.startsWith("☂")) it else "☂ $it" }, 12.sp, LocalSize.current.width - 28.dp)
                }
            }
        }
    }
}

/* ---------- 4 × 2: radar on the left; rain start, end, agreement and 12-hour bars on the right ---------- */
class RadarWideWidget : RadarWidget() {
    @Composable override fun Radar(f: WidgetForecast?, p: RadarPictures?, bg: WidgetBackground) {
        if (f == null) return Empty(bg)
        val size = LocalSize.current
        val d = LocalContext.current.resources.displayMetrics.density
        val picW = size.width * 0.47f
        val right = size.width - picW - 28.dp
        Frame(bg, f.sky, WidgetShape.ROUNDED, padding = 0.dp) {
            Row(GlanceModifier.fillMaxSize()) {
                Box(GlanceModifier.width(picW).fillMaxHeight().padding(if (bg == WidgetBackground.CLEAR) 0.dp else 6.dp)) {
                    Picture(p?.now, t("Rain radar around %s", f.place), GlanceModifier.fillMaxSize().cornerRadius(20.dp))
                    Box(GlanceModifier.padding(8.dp)) { Label(t("Radar") + " · ${p?.nowTime?.let { clock(it, f) } ?: "–"}") }
                }
                Column(GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 10.dp, end = 14.dp, top = 12.dp, bottom = 10.dp)) {
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        T(f.place, 14.sp, FontWeight.Medium)
                        Spacer(GlanceModifier.defaultWeight())
                        Spacer(GlanceModifier.width(6.dp))
                        AgreeReload(f, 10.sp, agree = false, width = right - textWidth(LocalContext.current, f.place, 14.sp, FontWeight.Medium) - 8.dp)
                    }
                    FitT(rainOptions(f), 16.sp, right, light = true, modifier = GlanceModifier.padding(top = 6.dp))
                    FitT(if (f.rainEnd != null) rainDetailOptions(f) else agreeOptions(f).drop(1), 11.sp, right, muted = true)
                    Spacer(GlanceModifier.defaultWeight())
                    Image(ImageProvider(WidgetArt.rainBars((right.value * d).roundToInt(), (40 * d).roundToInt(), f.hours.take(12), d)),
                        contentDescription = t("Rain in the next 12 hours"), modifier = GlanceModifier.size(right, 40.dp))
                    Row(GlanceModifier.fillMaxWidth()) {
                        T(t("now"), 9.sp, muted = true)
                        Spacer(GlanceModifier.defaultWeight())
                        T("+12 h", 9.sp, muted = true)
                    }
                }
            }
        }
    }
}

/* ---------- 4 × 2: now, in 3 hours and in 6 hours ---------- */
class RadarFramesWidget : RadarWidget() {
    @Composable override fun Radar(f: WidgetForecast?, p: RadarPictures?, bg: WidgetBackground) {
        if (f == null) return Empty(bg)
        Frame(bg, f.sky, WidgetShape.ROUNDED, padding = 12.dp) {
            Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    T(f.place + " · " + t("rain"), 14.sp, FontWeight.Medium)
                    Spacer(GlanceModifier.defaultWeight())
                    T(rainLine(f), 11.sp, muted = true)
                }
                Spacer(GlanceModifier.height(8.dp))
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    val frames = listOf(p?.now?.let { (p.nowTime ?: 0L) to it }) + (p?.later ?: emptyList()).map { it }
                    (0 until 3).forEach { i ->
                        if (i > 0) Spacer(GlanceModifier.width(6.dp))
                        val fr = frames.getOrNull(i)
                        Box(GlanceModifier.defaultWeight().fillMaxHeight(), contentAlignment = Alignment.BottomStart) {
                            Picture(fr?.second, if (i == 0) t("Rain now") else t("Rain at %s", fr?.first?.let { clock(it, f) }), GlanceModifier.fillMaxSize().cornerRadius(14.dp))
                            Box(GlanceModifier.padding(6.dp)) { Label(if (i == 0) t("Now") else fr?.first?.let { clock(it, f) } ?: "–") }
                        }
                    }
                }
            }
        }
    }
}


/** Radar widgets also start the 15-minute radar refresh. */
abstract class RadarWidgetReceiver : BetterWeatherReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefresh.scheduleRadar(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetRefresh.cancelRadarIfUnused(context)
    }
}
