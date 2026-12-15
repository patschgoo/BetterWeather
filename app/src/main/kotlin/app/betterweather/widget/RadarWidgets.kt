package app.betterweather.widget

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
        val forecast = WidgetData.load(context)
        val pictures = RadarPictures.load(context)
        provideContent {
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
        Box(modifier.background(dark), contentAlignment = Alignment.Center) { T("Radar loading…", 11.sp, muted = true) }
    } else {
        Image(ImageProvider(bitmap), contentDescription = description, contentScale = ContentScale.Crop, modifier = modifier)
    }
}

@Composable
private fun Label(text: String, size: androidx.compose.ui.unit.TextUnit = 11.sp) {
    Box(GlanceModifier.background(shade).cornerRadius(9.dp).padding(horizontal = 7.dp, vertical = 3.dp)) { T(text, size) }
}

/* ---------- 2 × 2: the radar now, with when rain starts ---------- */
class RadarSmallWidget : RadarWidget() {
    @Composable override fun Radar(f: WidgetForecast?, p: RadarPictures?, bg: WidgetBackground) {
        if (f == null) return Empty(bg)
        Frame(bg, f.sky, WidgetShape.ROUNDED, padding = if (bg == WidgetBackground.CLEAR) 0.dp else 6.dp) {
            Box(GlanceModifier.fillMaxSize()) {
                Picture(p?.now, "Rain radar around ${f.place}", GlanceModifier.fillMaxSize().cornerRadius(20.dp))
                Column(GlanceModifier.fillMaxSize().padding(8.dp)) {
                    Label("${f.place} · ${p?.nowTime?.let { clock(it, f) } ?: "–"}")
                    Spacer(GlanceModifier.defaultWeight())
                    Label("☂ " + rainLine(f), 12.sp)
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
                    Picture(p?.now, "Rain radar around ${f.place}", GlanceModifier.fillMaxSize().cornerRadius(20.dp))
                    Box(GlanceModifier.padding(8.dp)) { Label("Radar · ${p?.nowTime?.let { clock(it, f) } ?: "–"}") }
                }
                Column(GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 10.dp, end = 14.dp, top = 12.dp, bottom = 10.dp)) {
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        T(f.place, 14.sp, FontWeight.Medium)
                        Spacer(GlanceModifier.defaultWeight())
                        AgreeReload(f, 10.sp, agree = false)
                    }
                    T(rainLine(f), 16.sp, light = true, modifier = GlanceModifier.padding(top = 6.dp))
                    T(f.rainEnd?.let { "until ${clock(it, f)} · ${f.rainSources}/${f.sourceCount} agree" } ?: "${f.agreeNow}/${f.sourceCount} agree", 11.sp, muted = true)
                    Spacer(GlanceModifier.defaultWeight())
                    Image(ImageProvider(WidgetArt.rainBars((right.value * d).roundToInt(), (40 * d).roundToInt(), f.hours.take(12), d)),
                        contentDescription = "Rain in the next 12 hours", modifier = GlanceModifier.size(right, 40.dp))
                    Row(GlanceModifier.fillMaxWidth()) {
                        T("now", 9.sp, muted = true)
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
                    T("${f.place} · rain", 14.sp, FontWeight.Medium)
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
                            Picture(fr?.second, "Rain " + if (i == 0) "now" else "at ${fr?.first?.let { clock(it, f) }}", GlanceModifier.fillMaxSize().cornerRadius(14.dp))
                            Box(GlanceModifier.padding(6.dp)) { Label(if (i == 0) "Now" else fr?.first?.let { clock(it, f) } ?: "–") }
                        }
                    }
                }
            }
        }
    }
}

class RadarSmallWidgetReceiver : RadarWidgetReceiver() { override val glanceAppWidget = RadarSmallWidget() }
class RadarWideWidgetReceiver : RadarWidgetReceiver() { override val glanceAppWidget = RadarWideWidget() }
class RadarFramesWidgetReceiver : RadarWidgetReceiver() { override val glanceAppWidget = RadarFramesWidget() }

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
