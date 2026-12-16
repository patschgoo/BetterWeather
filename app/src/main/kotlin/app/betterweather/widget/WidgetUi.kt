package app.betterweather.widget

import app.betterweather.settings.t

import app.betterweather.settings.Fmt

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.betterweather.MainActivity
import app.betterweather.R
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** The Background setting every widget has. Glass is the default. */
enum class WidgetBackground(val key: String, val label: String, val detail: String) {
    GLASS("glass", "Glass", "A frosted panel over your wallpaper."),
    CLEAR("clear", "Transparent", "Your wallpaper shows through, with a light shade so the text stays readable."),
    SKY("sky", "Sky", "Night blue, sunny blue or rainy grey, following the weather and the time of day.");

    companion object {
        val PREF = stringPreferencesKey("background")
        /** A widget's own pick, else the default from the Settings tab. */
        fun of(key: String?) = entries.firstOrNull { it.key == key }
            ?: entries.firstOrNull { it.key == app.betterweather.settings.AppSettings.current.widgetBackground } ?: GLASS
    }
}

enum class WidgetShape { ROUNDED, PILL, CIRCLE }

/** Background drawable for a style, sky and shape. In dark mode only glass changes, to dark glass (drawable-night); transparent gets a slightly deeper shade. */
@DrawableRes
fun backgroundRes(bg: WidgetBackground, sky: Sky, shape: WidgetShape): Int = when (bg) {
    WidgetBackground.CLEAR -> when (shape) {
        WidgetShape.ROUNDED -> R.drawable.widget_bg_clear_rounded
        WidgetShape.PILL -> R.drawable.widget_bg_clear_pill
        WidgetShape.CIRCLE -> R.drawable.widget_bg_clear_circle
    }
    WidgetBackground.GLASS -> when (shape) {
        WidgetShape.ROUNDED -> R.drawable.widget_bg_glass_rounded
        WidgetShape.PILL -> R.drawable.widget_bg_glass_pill
        WidgetShape.CIRCLE -> R.drawable.widget_bg_glass_circle
    }
    WidgetBackground.SKY -> when (sky) {
        Sky.NIGHT -> when (shape) {
            WidgetShape.ROUNDED -> R.drawable.widget_bg_sky_night_rounded
            WidgetShape.PILL -> R.drawable.widget_bg_sky_night_pill
            WidgetShape.CIRCLE -> R.drawable.widget_bg_sky_night_circle
        }
        Sky.DAY -> when (shape) {
            WidgetShape.ROUNDED -> R.drawable.widget_bg_sky_day_rounded
            WidgetShape.PILL -> R.drawable.widget_bg_sky_day_pill
            WidgetShape.CIRCLE -> R.drawable.widget_bg_sky_day_circle
        }
        Sky.RAIN -> when (shape) {
            WidgetShape.ROUNDED -> R.drawable.widget_bg_sky_rain_rounded
            WidgetShape.PILL -> R.drawable.widget_bg_sky_rain_pill
            WidgetShape.CIRCLE -> R.drawable.widget_bg_sky_rain_circle
        }
    }
}

internal val Ink = ColorProvider(Color.White)
internal val Muted = ColorProvider(Color(0xD9FFFFFF))
internal val Amber = ColorProvider(Color(0xFFFFD58A))

@Composable
internal fun T(text: String, size: TextUnit, weight: FontWeight = FontWeight.Normal, muted: Boolean = false, light: Boolean = false, thin: Boolean = false, maxLines: Int = 1, modifier: GlanceModifier = GlanceModifier, color: ColorProvider? = null) {
    Text(
        text, modifier = modifier, maxLines = maxLines,
        style = TextStyle(color = color ?: if (muted) Muted else Ink, fontSize = size, fontWeight = weight,
            fontFamily = if (thin) FontFamily("sans-serif-thin") else if (light) FontFamily("sans-serif-light") else null),
    )
}

/** The frame every widget shares: background, tap opens the app, padding. */
@Composable
internal fun Frame(bg: WidgetBackground, sky: Sky, shape: WidgetShape, padding: Dp = 14.dp, content: @Composable () -> Unit) {
    Box(
        GlanceModifier.fillMaxSize()
            .background(ImageProvider(backgroundRes(bg, sky, shape)))
            .clickable(actionStartActivity<MainActivity>())
            .padding(padding),
        contentAlignment = Alignment.TopStart,
    ) { content() }
}

@Composable
internal fun Icon(f: WidgetForecast?, size: Dp) {
    val c = f?.conditionNow ?: app.betterweather.core.model.Condition.PARTLY_CLOUDY
    Image(ImageProvider(WidgetArt.icon(c, f?.nightNow ?: false)), contentDescription = WidgetArt.describe(c), modifier = GlanceModifier.size(size))
}

/** Shown before the first forecast arrives or when every source failed. */
@Composable
internal fun Empty(bg: WidgetBackground, shape: WidgetShape = WidgetShape.ROUNDED) {
    Frame(bg, Sky.NIGHT, shape) {
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
            T("BetterWeather", 13.sp, FontWeight.Medium)
            T(t("Loading… tap to open"), 11.sp, muted = true)
        }
    }
}

internal fun deg(v: Double?): String = Fmt.temp(v)

internal fun clock(t: Long, f: WidgetForecast): String =
    Fmt.time(t, f.zone)

/** "Rain from 04:00" / "Dry for 12 hours". */
internal fun rainLine(f: WidgetForecast): String = f.rainStart?.let { t("Rain from %s", clock(it, f)) } ?: t("Dry for 12 hours")

internal fun agreeLine(f: WidgetForecast): String = t("%s of %s agree", f.agreeNow, f.sourceCount)

/** "18 km/h" with an arrow pointing where the wind blows; nothing when no source has wind. */
@Composable
internal fun WindLabel(f: WidgetForecast, size: TextUnit = 12.sp, muted: Boolean = true) {
    val kmh = f.windNow ?: return
    val d = androidx.glance.LocalContext.current.resources.displayMetrics.density
    androidx.glance.layout.Row(verticalAlignment = Alignment.CenterVertically) {
        f.windFromNow?.let { from ->
            Image(ImageProvider(WidgetArt.arrow(from, (size.value * 1.15f * d).roundToInt())), contentDescription = t("Wind from %s", compass(from)))
            androidx.glance.layout.Spacer(GlanceModifier.size(3.dp))
        }
        T("${Fmt.windFromKmh(kmh)} ${Fmt.windUnit}", size, muted = muted)
    }
}

/** Sixteen-point compass name for a direction the wind comes from. */
internal fun compass(deg: Double): String =
    t(listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")[((deg / 22.5).roundToInt()) % 16])

/** Hours since the forecast was loaded, when that is [STALE_HOURS] or more; else null. */
internal fun staleHours(f: WidgetForecast, now: Long = System.currentTimeMillis() / 1000): Int? =
    ((now - f.updatedAt) / 3600).toInt().takeIf { it >= STALE_HOURS }

internal const val STALE_HOURS = 2

/**
 * "8/9 agree · ↻ 22:00": tapping the reload part fetches new forecasts now. When the forecast is 2 hours old or more,
 * it reads "↻ 08:40 · 3 h old" in amber instead, so a widget that could not update is easy to spot.
 */
@Composable
internal fun AgreeReload(f: WidgetForecast, size: TextUnit = 11.sp, agree: Boolean = true) {
    val old = staleHours(f)
    val reload = GlanceModifier.clickable(androidx.glance.appwidget.action.actionRunCallback<ReloadAction>())
    androidx.glance.layout.Row(verticalAlignment = Alignment.CenterVertically) {
        if (old != null) {
            T(t("↻ %s · %s h old", clock(f.updatedAt, f), old), size, color = Amber, modifier = reload)
        } else {
            if (agree) T(t("%s/%s agree", f.agreeNow, f.sourceCount) + " · ", size, muted = true)
            T("↻ ${clock(f.updatedAt, f)}", size, muted = true, modifier = reload)
        }
    }
}

/**
 * The place's name, with an arrow before it when the widget follows where you are, and a ▾ that
 * says it can be tapped: tapping opens the place menu for this widget.
 */
@Composable
internal fun PlaceName(f: WidgetForecast, size: TextUnit, weight: FontWeight = FontWeight.Medium, muted: Boolean = false, suffix: String = "") {
    val context = androidx.glance.LocalContext.current
    val tap = if (f.widgetId != 0) GlanceModifier.clickable(actionStartActivity(WidgetPlaceActivity.intent(context, f.widgetId))) else GlanceModifier
    androidx.glance.layout.Row(tap, verticalAlignment = Alignment.CenterVertically) {
        if (f.followsYou) {
            Image(ImageProvider(R.drawable.ic_here), contentDescription = t("Where you are"), modifier = GlanceModifier.size((size.value * 0.85f).dp))
            androidx.glance.layout.Spacer(GlanceModifier.size(4.dp))
        }
        T(f.place, size, weight, muted = muted)
        if (f.widgetId != 0) T(" ▾", (size.value * 0.8f).sp, muted = true)
        if (f.warning) T(" ⚠", size, weight, color = Amber)
        if (suffix.isNotEmpty()) T(suffix, size, weight, muted = muted)
    }
}
