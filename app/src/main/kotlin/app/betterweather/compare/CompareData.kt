package app.betterweather.compare

import app.betterweather.core.consensus.Consensus
import app.betterweather.core.consensus.Stat
import app.betterweather.core.consensus.Stats
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.SourceForecast
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * One source's values along a chart's x axis; null where the source has no value. [weights] (same length, when
 * given) say how much each value counts in the median: more where the source is a local model.
 */
data class Series(val sourceId: String, val values: List<Double?>, val weights: List<Double>? = null)

/** What one chart draws: the x positions (epoch seconds) and one series per source. */
data class ChartData(val times: List<Long>, val series: List<Series>) {
    val isEmpty get() = series.all { s -> s.values.all { it == null } }

    /** Median and band of every source that has a value, per x position; null where none has. */
    val consensus: List<Stat?> by lazy {
        times.indices.map { i ->
            val with = series.mapNotNull { s -> s.values.getOrNull(i)?.let { it to (s.weights?.getOrNull(i) ?: 1.0) } }
            Stats.of(with.map { it.first }, weights = with.map { it.second })
        }
    }

    /** How many sources have at least one value in this chart. */
    val sourceCount: Int get() = series.count { s -> s.values.any { it != null } }
}

data class SourceLine(val sourceId: String, val label: String)

/** Everything the Compare screen draws for one view (48 hours or 10 days). */
data class CompareData(
    val sources: List<SourceLine>,
    val temperature: ChartData,
    /** Daily view only: the lows, drawn thinner under the highs. */
    val temperatureLow: ChartData?,
    val rain: ChartData,
    val rainChance: ChartData,
    val wind: ChartData,
    val cloud: ChartData,
)

/** Turns forecasts into chart data. Pure functions, unit tested. */
object CompareBuilder {

    /** Hourly view: [hours] whole hours starting at the hour that contains [now]. */
    fun hourly(forecasts: List<SourceForecast>, now: Long, hours: Int = 48): CompareData {
        val start = now - Math.floorMod(now, 3600L)
        val times = (0 until hours).map { start + it * 3600L }
        val sorted = forecasts.sortedWith(order)
        val lookup = sorted.associate { f -> f.sourceId to f.hourly.associateBy { it.time } }
        fun chart(pick: (HourlyPoint) -> Double?) = ChartData(
            times,
            sorted.map { f -> Series(f.sourceId, times.map { t -> lookup.getValue(f.sourceId)[t]?.let(pick) }, times.map(f::weightAt)) },
        )
        return CompareData(
            sources = sorted.map { SourceLine(it.sourceId, it.label) },
            temperature = chart { it.temperatureC },
            temperatureLow = null,
            rain = chart { it.precipitationMm },
            rainChance = chart { it.precipitationProbabilityPct },
            wind = chart { it.windSpeedMs },
            cloud = chart { it.cloudCoverPct },
        )
    }

    /** One day hour by hour, from local midnight to the next (23 or 25 hours on clock-change days). */
    fun day(forecasts: List<SourceForecast>, zone: ZoneId, date: LocalDate): CompareData {
        val start = date.atStartOfDay(zone).toEpochSecond().let { it + Math.floorMod(-it, 3600L) }
        val end = date.plusDays(1).atStartOfDay(zone).toEpochSecond()
        return hourly(forecasts, start, ((end - start + 3599) / 3600).toInt())
    }

    /**
     * Daily view: [days] local days from [today]. A source needs at least [minHours] hours of
     * a day to count for it, so a model that ends at noon doesn't report a fake low high.
     */
    fun daily(forecasts: List<SourceForecast>, zone: ZoneId, today: LocalDate, days: Int = 10, minHours: Int = 4): CompareData {
        val dates = (0 until days).map { today.plusDays(it.toLong()) }
        val times = dates.map { it.atStartOfDay(zone).toEpochSecond() }
        val sorted = forecasts.sortedWith(order)
        val byDay = sorted.associate { f ->
            f.sourceId to f.hourly.groupBy { Instant.ofEpochSecond(it.time).atZone(zone).toLocalDate() }
        }
        // As in the consensus: a source with clearly fewer hours of a day than the others (MET's 6-hour steps later on,
        // sources that start at the current hour) would show a high, low or total of only part of that day.
        fun covered(value: (HourlyPoint) -> Double?): (String, LocalDate) -> Boolean {
            val counts = byDay.mapValues { (_, d) -> d.mapValues { (_, pts) -> pts.count { value(it) != null } } }
            return { id, d ->
                val n = counts.getValue(id)[d] ?: 0
                n >= minHours && n >= counts.values.maxOf { it[d] ?: 0 } - Consensus.PARTIAL_DAY_SLACK_HOURS
            }
        }
        val byTemp = covered { it.temperatureC }
        val byRain = covered { it.precipitationMm }
        fun chart(whole: (String, LocalDate) -> Boolean, agg: (List<HourlyPoint>) -> Double?) = ChartData(
            times,
            sorted.map { f -> Series(f.sourceId, dates.map { d -> byDay.getValue(f.sourceId)[d]?.takeIf { whole(f.sourceId, d) }?.let(agg) },
                times.map { t -> f.weightAt(t + 12 * 3600) }) },
        )
        return CompareData(
            sources = sorted.map { SourceLine(it.sourceId, it.label) },
            temperature = chart(byTemp) { pts -> pts.mapNotNull { it.temperatureC }.maxOrNull() },
            temperatureLow = chart(byTemp) { pts -> pts.mapNotNull { it.temperatureC }.minOrNull() },
            rain = chart(byRain) { pts -> pts.mapNotNull { it.precipitationMm }.takeIf { it.isNotEmpty() }?.sum() },
            rainChance = chart(byRain) { pts -> pts.mapNotNull { it.precipitationProbabilityPct }.maxOrNull() },
            wind = chart(byTemp) { pts -> pts.mapNotNull { it.windSpeedMs }.maxOrNull() },
            cloud = chart(byTemp) { pts -> pts.mapNotNull { it.cloudCoverPct }.takeIf { it.isNotEmpty() }?.average() },
        )
    }

    private val order = compareBy<SourceForecast>({ app.betterweather.ui.theme.SourceColors.order(it.sourceId) }, { it.label })
}
