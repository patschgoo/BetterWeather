package app.betterweather.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.size

/*
 * Smart widgets: one widget per family that switches to the design made for its size when resized.
 * Between two designs' sizes, the smaller design is kept at its own size and centred.
 * Where two or three designs share a size (a "look"), the widget's settings pick one.
 */

/**
 * One design of a family, made for [cols] × [rows] cells. It fits once the widget is at least that big;
 * it grows up to [maxW] × [maxH] and is centred in anything larger that has no bigger design.
 */
class Design(
    val id: String,
    val label: String,
    val cols: Int,
    val rows: Int,
    val maxW: Dp = Dp.Infinity,
    val maxH: Dp = Dp.Infinity,
    val widget: () -> BetterWeatherWidget,
) {
    val minW: Dp get() = MIN_W[cols - 1]
    val minH: Dp get() = MIN_H[rows - 1]
    val slot: String get() = "$cols × $rows"

    companion object {
        // Smallest real size of 1-4 cells across launchers (5-column grids have the smallest cells).
        private val MIN_W = listOf(40.dp, 125.dp, 210.dp, 290.dp)
        private val MIN_H = listOf(40.dp, 125.dp, 225.dp)
    }
}

enum class WidgetFamily(val title: String, val designs: List<Design>) {
    WEATHER("Weather", listOf(
        Design("circle", "Weather circle", 1, 1, 120.dp, 120.dp) { CircleWidget() },
        Design("ring", "Agreement ring", 1, 1, 120.dp, 120.dp) { RingWidget() },
        Design("pill", "Weather pill", 2, 1, 340.dp, 100.dp) { PillWidget() },
        Design("square", "Weather square", 2, 2, 200.dp, 210.dp) { SquareWidget() },
        Design("rain_strip", "Rain strip", 4, 1, maxH = 100.dp) { RainStripWidget() },
        Design("day_parts", "Day at a glance", 4, 2, maxH = 230.dp) { DayPartsWidget() },
        Design("overview", "Forecast overview", 4, 3) { OverviewWidget() },
    )),
    CLOCK("Clock", listOf(
        Design("clock_line", "Clock line", 3, 1, 330.dp, 100.dp) { ClockLineWidget() },
        Design("slim_clock", "Clock bar", 4, 1, maxH = 100.dp) { SlimClockWidget() },
        Design("big_clock_glass", "Clock and week, glass", 4, 2, maxH = 240.dp) { BigClockGlassWidget() },
        Design("big_clock_clear", "Clock and week, transparent", 4, 2, maxH = 240.dp) { BigClockClearWidget() },
        Design("clock_rain", "Clock and rain", 4, 2, maxH = 240.dp) { ClockRainWidget() },
    )),
    RADAR("Radar", listOf(
        Design("radar_small", "Rain radar", 2, 2, 220.dp, 230.dp) { RadarSmallWidget() },
        Design("radar_wide", "Rain radar and timing", 4, 2) { RadarWideWidget() },
        Design("radar_frames", "Rain now, in 3 and 6 hours", 4, 2) { RadarFramesWidget() },
    )),
    WIND("Wind", listOf(
        Design("wind_circle", "Wind circle", 1, 1, 120.dp, 120.dp) { WindCircleWidget() },
        Design("wind_dial", "Wind compass", 2, 2, 200.dp, 210.dp) { WindDialWidget() },
        Design("wind_strip", "Wind strip", 4, 1, maxH = 100.dp) { WindStripWidget() },
    )),
    CHANGES("Forecast changes", listOf(
        Design("changes", "Changes since yesterday", 4, 2, maxH = 240.dp) { ChangesWidget() },
    ));

    /** Sizes that have more than one design, each with its designs; the first is the default. */
    val looks: Map<String, List<Design>> get() = designs.groupBy { it.slot }.filterValues { it.size > 1 }

    /** The design for a widget of this size: the largest that fits, using the chosen look where a size has several. */
    fun pick(width: Dp, height: Dp, chosen: Set<String> = emptySet()): Design {
        val fitting = designs.filter { it.minW <= width + 0.5.dp && it.minH <= height + 0.5.dp }
        if (fitting.isEmpty()) return designs.first()
        val best = fitting.maxBy { it.cols * it.rows }
        val same = fitting.filter { it.cols == best.cols && it.rows == best.rows }
        return same.firstOrNull { it.id in chosen } ?: same.first()
    }

    companion object {
        /** Per widget: ids of the looks picked in its settings, separated by ";". */
        val LOOKS = stringPreferencesKey("looks")

        fun chosen(value: String?): Set<String> = value?.split(';')?.filter { it.isNotBlank() }?.toSet().orEmpty()
    }
}

abstract class SmartWidget(val family: WidgetFamily) : BetterWeatherWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val radar = family == WidgetFamily.RADAR
        val loadedAt = WidgetData.version.value
        val load = suspend {
            // Radar pictures follow the set place, like the radar widgets always have.
            val forecast = if (radar) WidgetData.load(context) else WidgetData.load(context, WidgetData.placeOfOrNull(context, id))
                ?.let { f -> f.copy(widgetId = WidgetData.appWidgetId(context, id).takeIf { it != 0 } ?: f.widgetId) }
            forecast to (if (radar) RadarPictures.load(context) else null)
        }
        val first = load()
        provideContent {
            val (forecast, pictures) = rememberFresh(first, loadedAt, load)
            val prefs = currentState<Preferences>()
            Smart(forecast, WidgetBackground.of(prefs[WidgetBackground.PREF]), WidgetFamily.chosen(prefs[WidgetFamily.LOOKS]), pictures)
        }
    }

    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) = Smart(f, bg, emptySet(), RadarPictures.override)

    @Composable
    fun Smart(f: WidgetForecast?, bg: WidgetBackground, chosen: Set<String>, pictures: RadarPictures?) {
        val size = LocalSize.current
        val design = family.pick(size.width, size.height, chosen)
        val w = minOf(size.width, design.maxW)
        val h = minOf(size.height, design.maxH)
        val widget = design.widget()
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(GlanceModifier.size(w, h)) {
                CompositionLocalProvider(LocalSize provides DpSize(w, h)) {
                    if (widget is RadarWidget) widget.Radar(f, pictures, bg) else widget.Content(f, bg)
                }
            }
        }
    }
}

class WeatherWidget : SmartWidget(WidgetFamily.WEATHER)
class ClockWidget : SmartWidget(WidgetFamily.CLOCK)
class RadarWidgetSmart : SmartWidget(WidgetFamily.RADAR)
class WindWidget : SmartWidget(WidgetFamily.WIND)
class ChangesSmartWidget : SmartWidget(WidgetFamily.CHANGES)

class WeatherWidgetReceiver : BetterWeatherReceiver() { override val glanceAppWidget = WeatherWidget() }
class ClockWidgetReceiver : BetterWeatherReceiver() { override val glanceAppWidget = ClockWidget() }
class RadarSmartReceiver : RadarWidgetReceiver() { override val glanceAppWidget = RadarWidgetSmart() }
class WindWidgetReceiver : BetterWeatherReceiver() { override val glanceAppWidget = WindWidget() }
class ChangesWidgetReceiver : BetterWeatherReceiver() { override val glanceAppWidget = ChangesSmartWidget() }

/** The family a placed widget belongs to, from its receiver's class name. */
fun familyOf(receiverClass: String): WidgetFamily? = when {
    receiverClass.endsWith("WeatherWidgetReceiver") -> WidgetFamily.WEATHER
    receiverClass.endsWith("ClockWidgetReceiver") -> WidgetFamily.CLOCK
    receiverClass.endsWith("RadarSmartReceiver") -> WidgetFamily.RADAR
    receiverClass.endsWith("WindWidgetReceiver") -> WidgetFamily.WIND
    receiverClass.endsWith("ChangesWidgetReceiver") -> WidgetFamily.CHANGES
    else -> null
}
