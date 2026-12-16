package app.betterweather.widget

import app.betterweather.settings.t

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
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
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Base for all BetterWeather widgets: loads the shared forecast, reads the Background setting. */
abstract class BetterWeatherWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val loadedAt = WidgetData.version.value
        val load = suspend {
            WidgetData.load(context, WidgetData.placeOfOrNull(context, id))
                ?.let { f -> f.copy(widgetId = WidgetData.appWidgetId(context, id).takeIf { it != 0 } ?: f.widgetId) }
        }
        val first = load()
        provideContent {
            val forecast = rememberFresh(first, loadedAt, load)
            val bg = WidgetBackground.of(currentState<Preferences>()[WidgetBackground.PREF])
            Content(forecast, bg)
        }
    }

    @Composable abstract fun Content(f: WidgetForecast?, bg: WidgetBackground)
}

/**
 * What a widget drew first, loaded again whenever [WidgetData.version] ticks while the widget is still running, so a
 * new place, a reload or fresh forecasts show at once instead of after the next scheduled refresh.
 */
@Composable
internal fun <T> rememberFresh(first: T, loadedAt: Int, load: suspend () -> T): T {
    val version by WidgetData.version.collectAsState()
    var value by remember { mutableStateOf(first) }
    LaunchedEffect(version) { if (version != loadedAt) value = load() }
    return value
}

private val px: Float @Composable get() = LocalContext.current.resources.displayMetrics.density

/* ---------- 1 × 1 circle: icon and temperature ---------- */
class CircleWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg, WidgetShape.CIRCLE)
        Frame(bg, f.sky, WidgetShape.CIRCLE, padding = 4.dp) {
            Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(f, 28.dp)
                T(deg(f.tempNow), 22.sp, light = true)
            }
        }
    }
}

/* ---------- 1 × 1 ring: one segment per source, bright when it agrees ---------- */
class RingWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg, WidgetShape.CIRCLE)
        val size = LocalSize.current
        val d = minOf(size.width, size.height)
        Frame(bg, f.sky, WidgetShape.CIRCLE, padding = 0.dp) {
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(ImageProvider(WidgetArt.ring((d.value * px).roundToInt(), f.agreeNow, f.sourceCount, px)),
                    contentDescription = t("%s of %s sources agree", f.agreeNow, f.sourceCount), modifier = GlanceModifier.size(d))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T(deg(f.tempNow), 21.sp, light = true)
                    T(t("%s/%s agree", f.agreeNow, f.sourceCount), 9.sp, muted = true)
                }
            }
        }
    }
}

/* ---------- 2 × 1 pill, resizable to 4 × 1: temperature, rain, agreement; rain bars when wide ---------- */
class PillWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg, WidgetShape.PILL)
        val size = LocalSize.current
        Frame(bg, f.sky, WidgetShape.PILL, padding = 0.dp) {
            Row(GlanceModifier.fillMaxSize().padding(start = 12.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(f, 38.dp)
                Spacer(GlanceModifier.width(6.dp))
                Column {
                    T(deg(f.tempNow), 24.sp, light = true)
                    T(if (size.width < 200.dp) f.rainStart?.let { t("Rain %s", clock(it, f)) } ?: t("Dry") else rainLine(f), 11.sp, muted = true)
                    T(agreeLine(f), 11.sp, muted = true)
                }
                if (size.width >= 220.dp) {
                    Spacer(GlanceModifier.defaultWeight())
                    val w = minOf(size.width - 170.dp, 160.dp)
                    Image(ImageProvider(WidgetArt.rainBars((w.value * px).roundToInt(), (30 * px).roundToInt(), f.hours.take(12), px)),
                        contentDescription = t("Rain in the next 12 hours"), modifier = GlanceModifier.size(w, 30.dp))
                }
            }
        }
    }
}

/* ---------- 2 × 2: sky, big icon, temperature, high/low, source dots, 12-hour curve ---------- */
class SquareWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg)
        val size = LocalSize.current
        val inner = size.width - 28.dp
        Frame(bg, f.sky, WidgetShape.ROUNDED) {
            Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PlaceName(f, 13.sp)
                    Spacer(GlanceModifier.defaultWeight())
                    // A long name or the arrow leaves no room for "8/9 agree" at 2 × 2; the dots still show agreement.
                    AgreeReload(f, 10.sp, agree = size.width >= 200.dp || (f.place.length <= 6 && !f.followsYou))
                }
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    T(deg(f.tempNow), 40.sp, light = true)
                    Spacer(GlanceModifier.defaultWeight())
                    Icon(f, 46.dp)
                }
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    T(t("H %s L %s", deg(f.highToday), deg(f.lowToday)), 11.sp, muted = true)
                    Spacer(GlanceModifier.defaultWeight())
                    WindLabel(f, 11.sp)
                }
                Spacer(GlanceModifier.defaultWeight())
                Image(ImageProvider(WidgetArt.curve((inner.value * px).roundToInt(), (40 * px).roundToInt(), f.hours.take(13), px)),
                    contentDescription = t("Temperature and rain, next 12 hours"), modifier = GlanceModifier.size(inner, 40.dp))
                Row(GlanceModifier.fillMaxWidth()) {
                    T(t("Now"), 10.sp, muted = true)
                    Spacer(GlanceModifier.defaultWeight())
                    T(clock(f.hours[12].time, f), 10.sp, muted = true)
                }
            }
        }
    }
}

/* ---------- 4 × 1 rain strip: now, when rain starts and ends, 12-hour rain bars ---------- */
class RainStripWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg, WidgetShape.PILL)
        val size = LocalSize.current
        val barsW = minOf(maxOf(size.width - 230.dp, 70.dp), 140.dp)
        Frame(bg, f.sky, WidgetShape.PILL, padding = 0.dp) {
            Row(GlanceModifier.fillMaxSize().padding(start = 12.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(f, 42.dp)
                Spacer(GlanceModifier.width(6.dp))
                T(deg(f.tempNow), 30.sp, light = true)
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    T(rainLine(f), 13.sp, FontWeight.Medium)
                    T(f.rainStart?.let { s -> f.rainEnd?.let { t("until %s · %s/%s agree", clock(it, f), f.rainSources, f.sourceCount) } ?: t("%s/%s agree", f.rainSources, f.sourceCount) }
                        ?: agreeLine(f), 11.sp, muted = true)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Image(ImageProvider(WidgetArt.rainBars((barsW.value * px).roundToInt(), (28 * px).roundToInt(), f.hours.take(12), px)),
                        contentDescription = t("Rain in the next 12 hours"), modifier = GlanceModifier.size(barsW, 28.dp))
                    Row(GlanceModifier.width(barsW)) {
                        T(t("now"), 9.sp, muted = true)
                        Spacer(GlanceModifier.defaultWeight())
                        T("+12 h", 9.sp, muted = true)
                    }
                }
            }
        }
    }
}

/* ---------- 4 × 2 and 4 × 1: now, then night, morning, noon and evening ---------- */
class DayPartsWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg)
        val size = LocalSize.current
        if (size.height < 110.dp) {
            Frame(bg, f.sky, WidgetShape.PILL, padding = 0.dp) {
                Row(GlanceModifier.fillMaxSize().padding(start = 12.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(f, 38.dp)
                    T(deg(f.tempNow), 28.sp, light = true)
                    Spacer(GlanceModifier.width(8.dp))
                    f.parts.forEach { p -> Part(p, compact = true, modifier = GlanceModifier.defaultWeight()) }
                }
            }
            return
        }
        Frame(bg, f.sky, WidgetShape.ROUNDED) {
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.width(124.dp).fillMaxHeight()) {
                    PlaceName(f, 13.sp)
                    Icon(f, 52.dp)
                    T(deg(f.tempNow), 40.sp, light = true)
                    T("${WidgetArt.describe(f.conditionNow)} · ${deg(f.highToday)}/${deg(f.lowToday)}", 11.sp, muted = true)
                    WindLabel(f, 11.sp)
                }
                Spacer(GlanceModifier.width(8.dp))
                Row(GlanceModifier.defaultWeight().background(ImageProvider(app.betterweather.R.drawable.widget_panel)).padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    f.parts.forEach { p -> Part(p, compact = false, modifier = GlanceModifier.defaultWeight()) }
                }
            }
        }
    }

    @Composable private fun Part(p: DayPart, compact: Boolean, modifier: GlanceModifier) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            T(t(p.name), if (compact) 10.sp else 11.sp, muted = true)
            Image(ImageProvider(WidgetArt.icon(p.condition, p.night)), contentDescription = WidgetArt.describe(p.condition),
                modifier = GlanceModifier.size(if (compact) 22.dp else 30.dp))
            T(deg(p.tempC), if (compact) 14.sp else 17.sp, light = true)
        }
    }
}

/* ---------- 4 × 3: coloured 18-hour curve with spread and rain, then 5 days with an agree dot ---------- */
class OverviewWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg)
        val size = LocalSize.current
        val inner = size.width - 28.dp
        val chartH = (size.height - 175.dp).coerceIn(50.dp, 140.dp)
        Frame(bg, f.sky, WidgetShape.ROUNDED) {
            Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(f, 30.dp)
                    Spacer(GlanceModifier.width(6.dp))
                    T(deg(f.tempNow), 26.sp, light = true)
                    Spacer(GlanceModifier.width(8.dp))
                    Column(GlanceModifier.defaultWeight()) {
                        PlaceName(f, 13.sp)
                        T("${WidgetArt.describe(f.conditionNow)} · ${rainLine(f)}", 11.sp, muted = true)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        AgreeReload(f, 10.sp)
                        WindLabel(f, 11.sp)
                    }
                }
                Spacer(GlanceModifier.height(6.dp))
                Image(ImageProvider(WidgetArt.curve((inner.value * px).roundToInt(), (chartH.value * px).roundToInt(), f.hours.take(19), px)),
                    contentDescription = t("Temperature and rain, next 18 hours, median of %s sources", f.sourceCount), modifier = GlanceModifier.size(inner, chartH))
                Row(GlanceModifier.fillMaxWidth()) {
                    listOf(0, 6, 12, 18).forEachIndexed { k, i ->
                        if (k > 0) Spacer(GlanceModifier.defaultWeight())
                        T(if (i == 0) t("Now") else clock(f.hours[i].time, f), 10.sp, muted = true)
                    }
                }
                Spacer(GlanceModifier.defaultWeight())
                Row(GlanceModifier.fillMaxWidth()) {
                    f.days.forEach { d ->
                        Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                            T(d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, app.betterweather.settings.Fmt.locale), 11.sp, muted = true)
                            Image(ImageProvider(WidgetArt.icon(d.condition, false)), contentDescription = WidgetArt.describe(d.condition), modifier = GlanceModifier.size(24.dp))
                            T(deg(d.highC), 14.sp, light = true)
                            T(deg(d.lowC), 11.sp, muted = true)
                            Image(ImageProvider(WidgetArt.dot(d.agree, px)),
                                contentDescription = if (d.agree) t("Sources agree") else t("Sources disagree"),
                                modifier = GlanceModifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
    }
}

/* ---------- receivers ---------- */
abstract class BetterWeatherReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefresh.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetRefresh.cancelIfUnused(context)
    }
}


