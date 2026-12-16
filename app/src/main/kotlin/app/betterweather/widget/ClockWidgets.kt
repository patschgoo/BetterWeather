package app.betterweather.widget

import app.betterweather.settings.t

import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import app.betterweather.R
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/* Clock widgets: the clock and date tick on their own (TextClock); the weather updates hourly with the rest. */

@Composable
private fun ClockText(@LayoutRes layout: Int, modifier: GlanceModifier = GlanceModifier) {
    AndroidRemoteViews(RemoteViews(LocalContext.current.packageName, layout), modifier)
}

private val density: Float @Composable get() = LocalContext.current.resources.displayMetrics.density

@Composable
private fun Divider() {
    Box(GlanceModifier.fillMaxWidth().height(1.dp).background(Color(0x2EFFFFFF))) {}
}

/* ---------- 4 × 2: temperature, icon and clock; then four days with an agree dot ---------- */
abstract class BigClockWidget(private val forced: WidgetBackground) : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(forced)
        Frame(forced, f.sky, WidgetShape.ROUNDED, padding = 0.dp) {
            Column(GlanceModifier.fillMaxSize()) {
                Column(GlanceModifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                    val context = LocalContext.current
                    val inner = LocalSize.current.width - 32.dp
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PlaceName(f, 15.sp, FontWeight.Normal)
                        Spacer(GlanceModifier.defaultWeight())
                        AgreeReload(f, 11.sp, width = inner - placeNameWidth(context, f, 15.sp, FontWeight.Normal) - 6.dp)
                    }
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        T(deg(f.tempNow), 44.sp, thin = true)
                        Spacer(GlanceModifier.width(6.dp))
                        Icon(f, 44.dp)
                        Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.CenterEnd) { ClockText(R.layout.widget_clock_xl) }
                    }
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        // The date on the right is drawn by the launcher; measure today's date to leave room for it.
                        val date = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", app.betterweather.settings.Fmt.locale).format(java.time.LocalDate.now())
                        val room = inner - windLabelWidth(context, f, 13.sp) - textWidth(context, date, 14.sp) - 8.dp
                        val hl = "${deg(f.highToday)}/${deg(f.lowToday)}  "
                        FitT(listOf("${WidgetArt.describe(f.conditionNow)}  $hl", hl), 13.sp, room, muted = true, minScale = 0.85f)
                        WindLabel(f, 13.sp)
                        Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.CenterEnd) { ClockText(R.layout.widget_clock_date) }
                    }
                }
                // On a low 4 × 2 (five-column home screens) the four days have no room; clock, weather and date stay.
                if (LocalSize.current.height < 160.dp) return@Column
                Spacer(GlanceModifier.height(8.dp))
                Divider()
                Row(GlanceModifier.fillMaxWidth().defaultWeight().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    f.days.take(4).forEach { d ->
                        Column(GlanceModifier.defaultWeight().padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                T(d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, app.betterweather.settings.Fmt.locale), 12.sp, muted = true)
                                Spacer(GlanceModifier.width(4.dp))
                                Image(ImageProvider(WidgetArt.dot(d.agree, density)),
                                    contentDescription = if (d.agree) t("Sources agree") else t("Sources disagree"))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(ImageProvider(WidgetArt.icon(d.condition, false)), contentDescription = WidgetArt.describe(d.condition),
                                    modifier = GlanceModifier.size(22.dp))
                                Spacer(GlanceModifier.width(3.dp))
                                T("${deg(d.highC)}/${deg(d.lowC)}", 13.sp, light = true)
                            }
                        }
                    }
                }
            }
        }
    }
}

class BigClockGlassWidget : BigClockWidget(WidgetBackground.GLASS)
class BigClockClearWidget : BigClockWidget(WidgetBackground.CLEAR)

/* ---------- 4 × 2: clock first, then a 12-hour rain graph ---------- */
class ClockRainWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg)
        val size = LocalSize.current
        val inner = size.width - 32.dp
        val graphH = (size.height - 128.dp).coerceIn(28.dp, 70.dp)
        Frame(bg, f.sky, WidgetShape.ROUNDED, padding = 16.dp) {
            Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Column {
                        ClockText(R.layout.widget_clock_xl)
                        ClockText(R.layout.widget_clock_date)
                    }
                    Spacer(GlanceModifier.defaultWeight())
                    Column(horizontalAlignment = Alignment.End) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T(deg(f.tempNow), 30.sp, thin = true)
                            Icon(f, 36.dp)
                        }
                        PlaceName(f, 12.sp, FontWeight.Normal, muted = true)
                        WindLabel(f, 12.sp)
                    }
                }
                Spacer(GlanceModifier.defaultWeight())
                Image(ImageProvider(WidgetArt.rainBars((inner.value * density).roundToInt(), (graphH.value * density).roundToInt(), f.hours.take(12), density)),
                    contentDescription = rainLine(f) + ", " + t("next 12 hours"), modifier = GlanceModifier.size(inner, graphH))
                Row(GlanceModifier.fillMaxWidth()) {
                    listOf(0, 4, 8, 11).forEachIndexed { k, i ->
                        if (k > 0) Spacer(GlanceModifier.defaultWeight())
                        T(if (i == 0) t("Now") else clock(f.hours[i].time, f), 10.sp, muted = true)
                    }
                }
            }
        }
    }
}

/* ---------- 4 × 1: clock and date left; temperature, icon and rain time right ---------- */
class SlimClockWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg, WidgetShape.PILL)
        Frame(bg, f.sky, WidgetShape.ROUNDED, padding = 0.dp) {
            Row(GlanceModifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column {
                    ClockText(R.layout.widget_clock_l)
                    ClockText(R.layout.widget_clock_date)
                }
                Spacer(GlanceModifier.defaultWeight())
                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T(deg(f.tempNow), 30.sp, thin = true)
                        Spacer(GlanceModifier.width(4.dp))
                        Icon(f, 34.dp)
                    }
                    PlaceName(f, 12.sp, FontWeight.Normal, muted = true, suffix = " · " + (f.rainStart?.let { t("rain %s", clock(it, f)) } ?: t("dry")))
                }
            }
        }
    }
}

/* ---------- 3 × 1: everything in one line from the left ---------- */
class ClockLineWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg, WidgetShape.PILL)
        Frame(bg, f.sky, WidgetShape.ROUNDED, padding = 0.dp) {
            Row(GlanceModifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column {
                    ClockText(R.layout.widget_clock_m)
                    ClockText(R.layout.widget_clock_date)
                }
                Spacer(GlanceModifier.width(12.dp))
                Icon(f, 30.dp)
                Spacer(GlanceModifier.width(4.dp))
                Column {
                    T(deg(f.tempNow), 24.sp, thin = true)
                    T(f.rainStart?.let { t("rain %s", clock(it, f)) } ?: t("dry"), 11.sp, muted = true)
                }
            }
        }
    }
}

