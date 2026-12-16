package app.betterweather.compare.charts

import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** How the x axis is labelled: by hour (48 h view) or by day (10-day view). */
class TimeAxis(val times: List<Long>, val daily: Boolean, val zone: ZoneId, private val locale: Locale = app.betterweather.settings.Fmt.locale,
               private val where: app.betterweather.core.model.Location? = null) {
    private val local = times.map { Instant.ofEpochSecond(it).atZone(zone) }

    /** Label under the axis at [i], or null for none. */
    fun label(i: Int): String? {
        val t = local[i]
        return when {
            daily -> t.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
            t.hour == 0 -> t.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
            t.hour % 6 == 0 -> app.betterweather.settings.Fmt.hour(t.toEpochSecond(), zone)
            else -> null
        }
    }

    /** Whether the label at [i] marks a new day and is drawn bold with a divider. */
    fun isDayStart(i: Int): Boolean = !daily && local[i].hour == 0

    /** Night hours are shaded: from sunset to sunrise at the place, else 17:00 to 08:00. */
    fun isNight(i: Int): Boolean = !daily && app.betterweather.widget.WidgetForecastBuilder.isNight(times[i] + 1800, zone, where)

    /** Short text for the tapped point's callout, e.g. "Thu 14:00" or "Thu". */
    fun pointName(i: Int): String {
        val t = local[i]
        val day = t.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
        return if (daily) day else "$day ${app.betterweather.settings.Fmt.time(t)}"
    }
}
