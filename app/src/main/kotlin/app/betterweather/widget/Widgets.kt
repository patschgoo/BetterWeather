package app.betterweather.widget

import app.betterweather.settings.t

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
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
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** Base for all BetterWeather widgets: loads the shared forecast, reads the Background setting. */
abstract class BetterWeatherWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        show(context, id, load = { savedOnly -> loadFor(context, id, savedOnly) }) { forecast ->
            Content(forecast, WidgetBackground.of(currentState<Preferences>()[WidgetBackground.PREF]))
        }
    }

    protected suspend fun loadFor(context: Context, id: GlanceId, savedOnly: Boolean): WidgetForecast? =
        WidgetData.load(context, WidgetData.placeOfOrNull(context, id), savedOnly = savedOnly)
            ?.let { f -> f.copy(widgetId = WidgetData.appWidgetId(context, id).takeIf { it != 0 } ?: f.widgetId) }

    /**
     * Draws [content] with what [load] gives. Until the first drawing after a restart, Android shows a spinner in the
     * widget's place, so this never waits long for the network: after [FIRST_DRAW_MS] it draws what the phone has saved
     * (load(true)) and swaps in the fresh data when it arrives.
     */
    protected suspend fun <T> show(context: Context, id: GlanceId, load: suspend (savedOnly: Boolean) -> T, content: @Composable (T) -> Unit) {
        val loadedAt = WidgetData.version.value
        val widgetId = WidgetData.appWidgetId(context, id)
        val (first, pending) = firstData(load)
        provideContent {
            content(rememberFresh(first, loadedAt, pending) { load(false) })
            SideEffect { WidgetData.drew(widgetId) }
        }
    }

    @Composable abstract fun Content(f: WidgetForecast?, bg: WidgetBackground)
}

/** How long a widget waits for fresh data before it draws the saved forecast. */
internal const val FIRST_DRAW_MS = 2_000L

/** What to draw first, and the load still running when that is only the saved data (null when it is done). */
internal suspend fun <T> firstData(load: suspend (savedOnly: Boolean) -> T): Pair<T, Deferred<T>?> {
    val fresh = WidgetData.loads.async { load(false) }
    // Wrapped, because null is a possible answer.
    val inTime = withTimeoutOrNull(FIRST_DRAW_MS) { listOf(fresh.await()) }
    return if (inTime != null) inTime[0] to null else load(true) to fresh
}

/**
 * What a widget drew first, replaced by [pending] when that arrives, and loaded again whenever [WidgetData.version]
 * ticks while the widget is still running, so a new place, a reload or fresh forecasts show at once instead of after
 * the next scheduled refresh.
 */
@Composable
internal fun <T> rememberFresh(first: T, loadedAt: Int, pending: Deferred<T>? = null, load: suspend () -> T): T {
    val version by WidgetData.version.collectAsState()
    var value by remember { mutableStateOf(first) }
    LaunchedEffect(version) {
        val fresh = if (version != loadedAt) load() else (pending ?: return@LaunchedEffect).await()
        // A newer tick has taken over: its data counts, not this one's.
        ensureActive()
        value = fresh
    }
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
                    // Inside the ring; when even "8/9" has no room the ring's segments still show agreement.
                    FitT(agreeOptions(f).drop(1), 9.sp, d * 0.68f, muted = true, minScale = 0.85f, hideIfNone = true)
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
                Icon(f, if (size.height < 60.dp) 30.dp else 38.dp)
                Spacer(GlanceModifier.width(6.dp))
                val w = minOf(size.width - 170.dp, 160.dp)
                val room = size.width - 74.dp - if (size.width >= 220.dp) w else 0.dp
                // A very low pill has room for one line: temperature and rain side by side.
                if (size.height < 60.dp) Row(verticalAlignment = Alignment.CenterVertically) {
                    T(deg(f.tempNow), 22.sp, light = true)
                    Spacer(GlanceModifier.width(6.dp))
                    FitT(rainOptions(f), 11.sp, room - textWidth(LocalContext.current, deg(f.tempNow), 22.sp, light = true) - 6.dp, muted = true, hideIfNone = true)
                } else Column {
                    T(deg(f.tempNow), 24.sp, light = true)
                    // Both small lines share one size, so they never look mismatched.
                    val context = LocalContext.current
                    val rain = fit(context, rainOptions(f), 11.sp, room) ?: (rainOptions(f).last() to widgetFloor(11.sp, 0.75f).sp)
                    val agree = fit(context, agreeOptions(f), 11.sp, room) ?: (agreeOptions(f).last() to widgetFloor(11.sp, 0.75f).sp)
                    val s = minOf(rain.second.value, agree.second.value).sp
                    T(rain.first, s, muted = true)
                    T(agree.first, s, muted = true)
                }
                if (size.width >= 220.dp) {
                    Spacer(GlanceModifier.defaultWeight())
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
                    // A long name leaves no room for "8/9 agree" at 2 × 2; the reload time stays.
                    Spacer(GlanceModifier.width(4.dp))
                    AgreeReload(f, 10.sp, width = inner - placeNameWidth(LocalContext.current, f, 13.sp) - 8.dp)
                }
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    T(deg(f.tempNow), 40.sp, light = true)
                    Spacer(GlanceModifier.defaultWeight())
                    Icon(f, 46.dp)
                }
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val hl = t("H %s L %s", deg(f.highToday), deg(f.lowToday))
                    FitT(listOf(hl, "${deg(f.highToday)}/${deg(f.lowToday)}"), 11.sp, inner - windLabelWidth(LocalContext.current, f, 11.sp) - 6.dp, muted = true, minScale = 0.85f)
                    Spacer(GlanceModifier.width(4.dp))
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
                val room = size.width - 100.dp - textWidth(LocalContext.current, deg(f.tempNow), 30.sp, light = true) - barsW
                Column(GlanceModifier.defaultWeight()) {
                    FitT(rainOptions(f), 13.sp, room, FontWeight.Medium)
                    FitT(rainDetailOptions(f), 11.sp, room, muted = true)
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
                    val each = (size.width - 74.dp - textWidth(LocalContext.current, deg(f.tempNow), 28.sp, light = true)) / f.parts.size.coerceAtLeast(1)
                    val (names, s) = partLabels(f, 10.sp, each, twoLines = false)
                    f.parts.forEachIndexed { i, p -> Part(p, compact = true, names[i], s, modifier = GlanceModifier.defaultWeight()) }
                }
            }
            return
        }
        Frame(bg, f.sky, WidgetShape.ROUNDED) {
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                // On a narrow 4 × 2 the left column gives up some room to the four day parts.
                val left = (size.width * 0.4f).coerceIn(104.dp, 124.dp)
                Column(GlanceModifier.width(left).fillMaxHeight()) {
                    PlaceName(f, 13.sp)
                    // On a low 4 × 2 the icon and temperature share a line, so nothing below runs into the edge.
                    if (size.height < 165.dp) Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(f, 34.dp)
                        Spacer(GlanceModifier.width(4.dp))
                        T(deg(f.tempNow), 30.sp, light = true)
                    } else {
                        Icon(f, 52.dp)
                        T(deg(f.tempNow), 40.sp, light = true)
                    }
                    // The icon above shows the sky, so the high/low stay when the words don't fit.
                    val hl = "${deg(f.highToday)}/${deg(f.lowToday)}"
                    FitT(listOf("${WidgetArt.describe(f.conditionNow)} · $hl", hl), 11.sp, left, muted = true, minScale = 0.85f)
                    WindLabel(f, 11.sp)
                }
                Spacer(GlanceModifier.width(8.dp))
                Row(GlanceModifier.defaultWeight().background(ImageProvider(app.betterweather.R.drawable.widget_panel)).padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    // A few dp less than each column, so neighbouring names never touch.
                    val each = (size.width - left - 36.dp) / f.parts.size.coerceAtLeast(1) - 12.dp
                    val (names, s) = partLabels(f, 11.sp, each, twoLines = true)
                    f.parts.forEachIndexed { i, p -> Part(p, compact = false, names[i], s, modifier = GlanceModifier.defaultWeight()) }
                }
            }
        }
    }

    /**
     * The four labels and their one shared size: the names ("Mitt på dagen" may take two lines), or, when one name
     * can't fit even small ("Mezzogiorno"), the hours they stand for, all four alike.
     */
    @Composable private fun partLabels(f: WidgetForecast, size: TextUnit, width: Dp, twoLines: Boolean): Pair<List<String>, TextUnit> {
        val context = LocalContext.current
        val names = f.parts.map { t(it.name) }
        sharedFit(context, names, size, width, minScale = 0.8f, twoLines = twoLines)?.let { return names to it }
        val hours = f.parts.map { clock(it.time, f) }
        return hours to (sharedFit(context, hours, size, width, minScale = 0.8f) ?: widgetFloor(size, 0.8f).sp)
    }

    @Composable private fun Part(p: DayPart, compact: Boolean, label: String, size: TextUnit, modifier: GlanceModifier) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            // Centred, also when a name takes two lines.
            T(label, size, muted = true, maxLines = 2, align = androidx.glance.text.TextAlign.Center)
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
                    val context = LocalContext.current
                    val room = inner - 44.dp - textWidth(context, deg(f.tempNow), 26.sp, light = true) -
                        maxOf(agreeReloadWidth(context, f, 10.sp), windLabelWidth(context, f, 11.sp)) - 4.dp
                    Column(GlanceModifier.defaultWeight()) {
                        PlaceName(f, 13.sp)
                        // Rain matters more than the sky's name (the icon shows the sky), so the name goes first.
                        FitT(rainOptions(f).map { "${WidgetArt.describe(f.conditionNow)} · $it" } + rainOptions(f), 11.sp, room, muted = true, minScale = 0.85f)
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
    /** Also called by Android after every restart, when the widget has nothing to show yet. */
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetRefresh.drawSoon(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefresh.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetRefresh.cancelIfUnused(context)
    }
}


