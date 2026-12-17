package app.betterweather.today

import app.betterweather.core.consensus.Consensus
import app.betterweather.core.consensus.ConsensusDay
import app.betterweather.core.consensus.Disagreement
import app.betterweather.core.consensus.HourPoints
import app.betterweather.core.model.Condition
import app.betterweather.core.model.SourceForecast
import app.betterweather.widget.WidgetForecast
import app.betterweather.widget.WidgetForecastBuilder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One hour tile: median temperature, the sky, and the median rain chance (null when no source gives one). */
data class HourTile(val time: Long, val tempC: Double?, val condition: Condition, val night: Boolean, val rainChancePct: Double?)

/** One row of the 10 days: medians of the sources' highs and lows, the sky at midday, and whether sources agree. */
data class DayRow(val date: LocalDate, val highC: Double?, val lowC: Double?, val condition: Condition, val agree: Boolean)

/** Everything the Today tab draws. */
data class TodayData(
    val now: WidgetForecast,
    val hours: List<HourTile>,
    val days: List<DayRow>,
    val flags: List<Disagreement>,
    /** Each day's consensus and per-source summary, for the note's detail line. */
    val consensusDays: List<ConsensusDay>,
    /** Sunrises and sunsets within the hour tiles, shown as thin markers between them. */
    val sunEvents: List<app.betterweather.core.model.Sun.Event> = emptyList(),
    /** Today's light at the place (twilights, sunrise, sunset), when its coordinates are known. */
    val light: app.betterweather.core.model.Sun.Light? = null,
    /** Local midnight that starts today, for the 24-hour light bar. */
    val dayStart: Long = 0L,
    /** Length of today in seconds (23 or 25 hours on clock-change days). */
    val dayLength: Long = 86_400L,
)

/** Builds [TodayData] from all sources. Pure, unit tested. */
object TodayBuilder {
    fun build(place: String, forecasts: List<SourceForecast>, now: Long, zone: ZoneId, hours: Int = 24, days: Int = 10,
              where: app.betterweather.core.model.Location? = null): TodayData {
        val consensus = Consensus()
        val summary = WidgetForecastBuilder.build(place, forecasts, now, zone, consensus = consensus, where = where)
        val hourStart = now - Math.floorMod(now, 3600L)
        val at = HourPoints.index(forecasts)

        val tiles = (0 until hours).map { i ->
            val t = hourStart + i * 3600L
            val pts = at(t)
            val wet = (pts.stat { it.precipitationMm }?.median ?: 0.0) >= 0.1
            HourTile(t, pts.stat { it.temperatureC }?.median, WidgetForecastBuilder.conditionAt(pts, wet),
                WidgetForecastBuilder.isNight(t, zone, where), pts.stat { it.precipitationProbabilityPct }?.median)
        }.filter { it.tempC != null }

        val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
        val daily = consensus.daily(forecasts, zone).filter { !it.date.isBefore(today) }.take(days)
        val flags = consensus.disagreements(daily, today)
        val flagged = flags.map { it.date }.toSet()
        val rows = daily.map { d ->
            val noon = d.date.atTime(13, 0).atZone(zone).toEpochSecond()
            DayRow(d.date, d.high?.median, d.low?.median,
                WidgetForecastBuilder.conditionAt(at(noon - Math.floorMod(noon, 3600L)), (d.rain?.median ?: 0.0) >= 1.0), d.date !in flagged)
        }
        val sun = where?.let { w -> tiles.lastOrNull()?.let { app.betterweather.core.model.Sun.events(now, it.time + 3600, w.latitude, w.longitude) } }.orEmpty()
        val dayStart = today.atStartOfDay(zone).toEpochSecond()
        val dayLength = today.plusDays(1).atStartOfDay(zone).toEpochSecond() - dayStart
        val light = where?.let { app.betterweather.core.model.Sun.light(dayStart, it.latitude, it.longitude, dayLength) }
        return TodayData(summary, tiles, rows, flags, daily, sun, light, dayStart, dayLength)
    }
}
