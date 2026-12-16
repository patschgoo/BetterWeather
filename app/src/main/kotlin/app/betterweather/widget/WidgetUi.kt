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
internal fun T(text: String, size: TextUnit, weight: FontWeight = FontWeight.Normal, muted: Boolean = false, light: Boolean = false, thin: Boolean = false, maxLines: Int = 1, modifier: GlanceModifier = GlanceModifier, color: ColorProvider? = null,
              align: androidx.glance.text.TextAlign? = null) {
    Text(
        text, modifier = modifier, maxLines = maxLines,
        style = TextStyle(color = color ?: if (muted) Muted else Ink, fontSize = size, fontWeight = weight, textAlign = align,
            fontFamily = if (thin) FontFamily("sans-serif-thin") else if (light) FontFamily("sans-serif-light") else null),
    )
}

/**
 * How wide [text] is in a widget, in dp, drawn like [T] draws it. Widgets can't shrink text to fit by themselves,
 * so the widgets measure their longer lines with this and pick a size (or a shorter text) that fits.
 */
internal fun textWidth(context: android.content.Context, text: String, size: TextUnit, weight: FontWeight = FontWeight.Normal,
                       light: Boolean = false, thin: Boolean = false): Dp {
    val dm = context.resources.displayMetrics
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, size.value, dm)
        typeface = when {
            thin -> android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL)
            light -> android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
            weight == FontWeight.Bold -> android.graphics.Typeface.DEFAULT_BOLD
            weight == FontWeight.Medium -> android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            else -> android.graphics.Typeface.DEFAULT
        }
    }
    return (paint.measureText(text) / dm.density).dp
}

/**
 * The first of [options] that fits [width], at the largest size from [size] down to [minScale] × [size]; null when
 * none fits even at the smallest size. Options go from the fullest text to the shortest.
 */
internal fun fit(context: android.content.Context, options: List<String>, size: TextUnit, width: Dp, weight: FontWeight = FontWeight.Normal,
                 light: Boolean = false, thin: Boolean = false, minScale: Float = 0.75f): Pair<String, TextUnit>? {
    val smallest = widgetFloor(size, minScale)
    for (o in options) {
        var s = size.value
        while (s >= smallest - 0.01f) {
            // A little slack: the launcher's font can be a touch wider than the one measured here.
            if (textWidth(context, o, s.sp, weight, light, thin).value * 1.1f + 2f <= width.value) return o to s.sp
            s -= 0.5f
        }
    }
    return null
}

/** Widget text never shrinks below 8 sp (or its own size, if that is already smaller): smaller is hard to read. */
internal const val WIDGET_MIN_SP = 8f

internal fun widgetFloor(size: TextUnit, minScale: Float): Float = maxOf(size.value * minScale, minOf(size.value, WIDGET_MIN_SP))

/**
 * One size for a row of labels (day parts, hours): the largest from [size] down at which every one of [texts] fits
 * [width] (on two lines, broken between words, with [twoLines]); null when one never fits.
 */
internal fun sharedFit(context: android.content.Context, texts: List<String>, size: TextUnit, width: Dp, minScale: Float = 0.75f,
                       twoLines: Boolean = false, weight: FontWeight = FontWeight.Normal, light: Boolean = false): TextUnit? {
    var s = size.value
    while (s >= widgetFloor(size, minScale) - 0.01f) {
        val at = s.sp
        val ok = texts.all { x ->
            fit(context, listOf(x), at, width, weight, light, minScale = 1f) != null ||
                (twoLines && ' ' in x && twoLineSize(context, x, at, width, weight, light, false, 1f) != null)
        }
        if (ok) return at
        s -= 0.5f
    }
    return null
}

/** The largest size at which [text], wrapped between words like a TextView does, fills at most two lines of [width]. */
private fun twoLineSize(context: android.content.Context, text: String, size: TextUnit, width: Dp, weight: FontWeight, light: Boolean,
                        thin: Boolean, minScale: Float): TextUnit? {
    val words = text.split(' ')
    var s = size.value
    while (s >= widgetFloor(size, minScale) - 0.01f) {
        val room = (width.value - 2f) / 1.1f
        val w = { x: String -> textWidth(context, x, s.sp, weight, light, thin).value }
        var lines = 1
        var line = ""
        var ok = true
        for (word in words) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (w(next) <= room) line = next
            else if (w(word) <= room) { lines++; line = word } else { ok = false; break }
        }
        if (ok && lines <= 2) return s.sp
        s -= 0.5f
    }
    return null
}

/**
 * One line of text that fits [width] in every language: it shrinks a little, then falls back to a shorter option, so
 * it is never cut off mid-word. When nothing fits, it shows the last option at the smallest size (ending in "…"),
 * or nothing with [hideIfNone].
 */
@Composable
internal fun FitT(options: List<String>, size: TextUnit, width: Dp, weight: FontWeight = FontWeight.Normal, muted: Boolean = false,
                  light: Boolean = false, thin: Boolean = false, modifier: GlanceModifier = GlanceModifier, color: ColorProvider? = null,
                  minScale: Float = 0.75f, hideIfNone: Boolean = false, twoLines: Boolean = false) {
    val context = androidx.glance.LocalContext.current
    for (o in options.filter { it.isNotEmpty() }) {
        fit(context, listOf(o), size, width, weight, light, thin, minScale)?.let { (text, s) ->
            T(text, s, weight, muted = muted, light = light, thin = thin, modifier = modifier, color = color)
            return
        }
        // Two lines, broken between words, at the largest size where both lines fit.
        if (twoLines && ' ' in o) {
            twoLineSize(context, o, size, width, weight, light, thin, minScale)?.let { s ->
                T(o, s, weight, muted = muted, light = light, thin = thin, maxLines = 2, modifier = modifier, color = color)
                return
            }
        }
    }
    if (hideIfNone) return
    T(options.last(), widgetFloor(size, minScale).sp, weight, muted = muted, light = light, thin = thin, modifier = modifier, color = color)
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

/** Rain lines from longest to shortest, for [FitT]: "Rain from 04:00", "Rain 04:00", "☂ 04:00" (or "Dry for 12 hours", "Dry"). */
internal fun rainOptions(f: WidgetForecast): List<String> = f.rainStart?.let { listOf(rainLine(f), t("Rain %s", clock(it, f)), "☂ " + clock(it, f)) }
    ?: listOf(rainLine(f), t("Dry"))

/** Agreement from longest to shortest: "8 of 9 agree", "8/9 agree", "8/9". */
internal fun agreeOptions(f: WidgetForecast): List<String> =
    listOf(agreeLine(f), t("%s/%s agree", f.agreeNow, f.sourceCount), "${f.agreeNow}/${f.sourceCount}")

/** The line under "Rain from …": "until 12:00 · 8/9 agree", shorter when room is tight; agreement when dry. */
internal fun rainDetailOptions(f: WidgetForecast): List<String> = when {
    f.rainStart == null -> agreeOptions(f)
    f.rainEnd != null -> listOf(t("until %s · %s/%s agree", clock(f.rainEnd, f), f.rainSources, f.sourceCount),
        "– ${clock(f.rainEnd, f)} · ${f.rainSources}/${f.sourceCount}", "– ${clock(f.rainEnd, f)}")
    else -> listOf(t("%s/%s agree", f.rainSources, f.sourceCount), "${f.rainSources}/${f.sourceCount}")
}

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
internal fun AgreeReload(f: WidgetForecast, size: TextUnit = 11.sp, agree: Boolean = true, width: Dp = Dp.Infinity) {
    val context = androidx.glance.LocalContext.current
    val old = staleHours(f)
    val reload = GlanceModifier.clickable(androidx.glance.appwidget.action.actionRunCallback<ReloadAction>())
    val time = "↻ ${clock(f.updatedAt, f)}"
    androidx.glance.layout.Row(verticalAlignment = Alignment.CenterVertically) {
        if (old != null) {
            // When room is short, the amber time alone still says the widget is behind.
            FitT(listOf(t("↻ %s · %s h old", clock(f.updatedAt, f), old), time), size, width, color = Amber, modifier = reload, minScale = 0.85f)
        } else {
            val both = t("%s/%s agree", f.agreeNow, f.sourceCount) + " · "
            val s = if (agree) fit(context, listOf(both + time), size, width, minScale = 0.85f)?.second else null
            if (s != null) T(both, s, muted = true)
            T(time, s ?: size, muted = true, modifier = reload)
        }
    }
}

/** How wide [AgreeReload] is at [size]. */
internal fun agreeReloadWidth(context: android.content.Context, f: WidgetForecast, size: TextUnit, agree: Boolean = true): Dp {
    val old = staleHours(f)
    val text = if (old != null) t("↻ %s · %s h old", clock(f.updatedAt, f), old)
        else (if (agree) t("%s/%s agree", f.agreeNow, f.sourceCount) + " · " else "") + "↻ ${clock(f.updatedAt, f)}"
    return textWidth(context, text, size) + 2.dp
}

/** How wide [WindLabel] is at [size]; zero when there is no wind. */
internal fun windLabelWidth(context: android.content.Context, f: WidgetForecast, size: TextUnit): Dp {
    val kmh = f.windNow ?: return 0.dp
    return textWidth(context, "${Fmt.windFromKmh(kmh)} ${Fmt.windUnit}", size) + (if (f.windFromNow != null) (size.value * 1.15f + 3f).dp else 0.dp) + 2.dp
}

/** How wide [PlaceName] is: arrow, name, ▾ and ⚠. */
internal fun placeNameWidth(context: android.content.Context, f: WidgetForecast, size: TextUnit, weight: FontWeight = FontWeight.Medium): Dp {
    var w = textWidth(context, f.place, size, weight)
    if (f.followsYou) w += (size.value * 0.85f + 4f).dp
    if (f.widgetId != 0) w += textWidth(context, " ▾", (size.value * 0.8f).sp)
    if (f.warning) w += textWidth(context, " ⚠", size, weight)
    return w + 2.dp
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
