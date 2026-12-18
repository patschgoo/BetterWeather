package app.betterweather.core.consensus

import app.betterweather.core.model.SourceForecast
import app.betterweather.core.model.Variable
import app.betterweather.core.model.HourlyPoint
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** The consensus of all sources for one hour. */
data class ConsensusHour(val time: Long, val stats: Map<Variable, Stat>) {
    operator fun get(v: Variable): Stat? = stats[v]
}

/** One source's summary of one local day, for the per-day source table. */
data class DailySummary(
    val sourceId: String,
    val label: String,
    val date: LocalDate,
    val highC: Double?,
    val lowC: Double?,
    val rainMm: Double?,
    val maxRainChancePct: Double?,
    val maxWindMs: Double?,
    val hours: Int,
    /** Hours with a temperature (MET Norway has only four a day beyond about 2.5 days). */
    val tempHours: Int = hours,
    /** Hours with a rain amount. */
    val rainHours: Int = hours,
    /** How much this source counts in the day's medians: more for a local model (see SourceForecast.weightAt). */
    val weight: Double = 1.0,
)

/** The consensus of all sources for one local day. */
data class ConsensusDay(
    val date: LocalDate,
    val high: Stat?,
    val low: Stat?,
    val rain: Stat?,
    val rainChance: Stat?,
    val maxWind: Stat?,
    val sources: List<DailySummary>,
)

enum class DisagreementKind { RAIN, TEMPERATURE, WIND }

/** A plain-language warning that sources disagree, e.g. "Models disagree on rain Thursday". */
/**
 * One clear disagreement. [message] is English; apps that translate build their own text from the other fields:
 * [daysAhead] (0 today, 1 tomorrow, more: say the weekday), [aboutHigh] (temperature: the high, not the low)
 * and [rangeC] (temperature: the rounded spread band in °C).
 */
data class Disagreement(
    val date: LocalDate,
    val kind: DisagreementKind,
    val message: String,
    val daysAhead: Long = 0,
    val aboutHigh: Boolean = false,
    val rangeC: Pair<Int, Int>? = null,
)

/**
 * Combines forecasts from several sources. Pure functions without Android code, so the
 * app, the widget and the tests all share the same maths.
 */
class Consensus(private val config: ConsensusConfig = ConsensusConfig()) {
    private companion object {
        /** A day may miss this many hours (a missing first hour, a clock change) and still count as whole. */
        const val PARTIAL_DAY_SLACK_HOURS = 2
    }

    private val hourlyVariables = listOf(
        Variable.TEMPERATURE, Variable.PRECIPITATION_PROBABILITY, Variable.PRECIPITATION,
        Variable.WIND_SPEED, Variable.WIND_GUST, Variable.CLOUD_COVER,
    )

    /**
     * Per hour, the consensus of every source that has a value for that hour.
     * Hours are aligned on exact timestamps (all sources use whole UTC hours).
     */
    fun hourly(forecasts: List<SourceForecast>, from: Long? = null, until: Long? = null): List<ConsensusHour> {
        val times = sortedSetOf<Long>()
        for (f in forecasts) for (p in f.hourly) {
            if (from != null && p.time < from) continue
            if (until != null && p.time >= until) continue
            times += p.time
        }
        val at = HourPoints.index(forecasts)
        return times.map { time ->
            val points = at(time)
            val stats = hourlyVariables.mapNotNull { v -> points.stat(config, v::of)?.let { v to it } }.toMap()
            ConsensusHour(time, stats)
        }
    }

    /** Agreement from 0 (wildly different) to 100 (identical) for one variable at one hour. */
    fun agreement(stat: Stat, variable: Variable): Int {
        if (stat.count < 2) return 100
        val zero = config.agreementZeroSpread[variable] ?: return 100
        return (100.0 * (1.0 - stat.spread / zero)).coerceIn(0.0, 100.0).roundToInt()
    }

    /** Overall agreement for a span of hours: the mean of temperature, rain chance and wind agreement. */
    fun agreement(hours: List<ConsensusHour>): Int? {
        val scores = hours.flatMap { h ->
            listOf(Variable.TEMPERATURE, Variable.PRECIPITATION_PROBABILITY, Variable.WIND_SPEED)
                .mapNotNull { v -> h[v]?.let { agreement(it, v) } }
        }
        return if (scores.isEmpty()) null else scores.average().roundToInt()
    }

    /** Each source's summary per local day. Days with fewer than [minHours] hours of data are left out. */
    fun dailySummaries(forecasts: List<SourceForecast>, zone: ZoneId, minHours: Int = 4): List<DailySummary> =
        forecasts.flatMap { f ->
            f.hourly.groupBy { Instant.ofEpochSecond(it.time).atZone(zone).toLocalDate() }
                .filter { it.value.size >= minHours }
                .map { (date, pts) ->
                    val temps = pts.mapNotNull { it.temperatureC }
                    val rain = pts.mapNotNull { it.precipitationMm }
                    DailySummary(
                        sourceId = f.sourceId,
                        label = f.label,
                        date = date,
                        highC = temps.maxOrNull(),
                        lowC = temps.minOrNull(),
                        rainMm = if (rain.isEmpty()) null else rain.sum(),
                        maxRainChancePct = pts.mapNotNull { it.precipitationProbabilityPct }.maxOrNull(),
                        maxWindMs = pts.mapNotNull { it.windSpeedMs }.maxOrNull(),
                        hours = pts.size,
                        tempHours = temps.size,
                        rainHours = rain.size,
                        weight = f.weightAt(pts[pts.size / 2].time),
                    )
                }
        }

    /** The consensus per local day, with each source's own summary for the source table. */
    fun daily(forecasts: List<SourceForecast>, zone: ZoneId, minHours: Int = 4): List<ConsensusDay> =
        dailySummaries(forecasts, zone, minHours).groupBy { it.date }.toSortedMap().map { (date, all) ->
            val s = comparable(all)
            ConsensusDay(
                date = date,
                high = weighted(s, DailySummary::highC),
                low = weighted(s, DailySummary::lowC),
                rain = weighted(s, DailySummary::rainMm),
                rainChance = weighted(s, DailySummary::maxRainChancePct),
                maxWind = weighted(s, DailySummary::maxWindMs),
                sources = s.sortedBy { it.label },
            )
        }

    private fun weighted(day: List<DailySummary>, pick: (DailySummary) -> Double?): Stat? {
        val with = day.mapNotNull { d -> pick(d)?.let { it to d.weight } }
        return Stats.of(with.map { it.first }, config, with.map { it.second })
    }

    /**
     * Days where sources clearly disagree, as plain-language flags.
     * [today] decides whether a day is called "today", "tomorrow" or by its weekday.
     */
    fun disagreements(days: List<ConsensusDay>, today: LocalDate, locale: Locale = Locale.ENGLISH): List<Disagreement> =
        days.flatMap { all ->
            // One or two far-off sources alone are not a disagreement (see [farOff]); judge the rest.
            val day = trimmed(all)
            val name = dayName(day.date, today, locale)
            val ahead = java.time.temporal.ChronoUnit.DAYS.between(today, day.date)
            buildList {
                val chances = day.sources.mapNotNull { it.maxRainChancePct }
                val totals = day.sources.mapNotNull { it.rainMm }
                val chanceSplit = chances.size >= 2 && chances.max() >= config.rainChanceHigh && chances.min() <= config.rainChanceLow
                val amountSplit = totals.size >= 2 && totals.max() >= config.rainWetMm && totals.min() <= config.rainDryMm
                if (chanceSplit || amountSplit) add(Disagreement(day.date, DisagreementKind.RAIN, "Models disagree on rain $name", ahead))

                val high = day.high
                val low = day.low
                if (high != null && high.count >= 2 && high.spread > config.temperatureSpreadC) {
                    add(Disagreement(day.date, DisagreementKind.TEMPERATURE,
                        "Models disagree on the high $name (${high.bandLow.roundToInt()}° to ${high.bandHigh.roundToInt()}°)",
                        ahead, aboutHigh = true, rangeC = high.bandLow.roundToInt() to high.bandHigh.roundToInt()))
                } else if (low != null && low.count >= 2 && low.spread > config.temperatureSpreadC) {
                    add(Disagreement(day.date, DisagreementKind.TEMPERATURE,
                        "Models disagree on the low $name (${low.bandLow.roundToInt()}° to ${low.bandHigh.roundToInt()}°)",
                        ahead, rangeC = low.bandLow.roundToInt() to low.bandHigh.roundToInt()))
                }
                val wind = day.maxWind
                if (wind != null && wind.count >= 2 && wind.spread > config.windSpreadMs) {
                    add(Disagreement(day.date, DisagreementKind.WIND, "Models disagree on wind $name", ahead))
                }
            }
        }

    /** [day] without its far-off values, with the high, low and wind recomputed from the rest. */
    fun trimmed(day: ConsensusDay): ConsensusDay {
        val outliers = Outliers.of(day, config)
        if (outliers.isEmpty()) return day
        val s = Outliers.without(day.sources, outliers)
        return day.copy(
            high = weighted(s, DailySummary::highC), low = weighted(s, DailySummary::lowC),
            rain = weighted(s, DailySummary::rainMm), rainChance = weighted(s, DailySummary::maxRainChancePct),
            maxWind = weighted(s, DailySummary::maxWindMs), sources = s,
        )
    }

    /**
     * Days where one or two sources are far off while the rest agree: no disagreement, but worth a quiet line.
     * Outliers in a column whose kind is already a disagreement that day are left to the banner.
     */
    fun farOff(days: List<ConsensusDay>, today: LocalDate): List<FarOffDay> {
        val flagged = disagreements(days, today).map { it.date to it.kind }.toSet()
        return days.mapNotNull { day ->
            val out = Outliers.of(day, config).filter { (day.date to it.column.kind) !in flagged }
            if (out.isEmpty()) return@mapNotNull null
            val others = out.map { it.column }.distinct().associateWith { col ->
                val ids = out.filter { it.column == col }.map { it.sourceId }.toSet()
                val v = day.sources.filter { it.sourceId !in ids }.mapNotNull { col.of(it) }
                v.min() to v.max()
            }
            FarOffDay(day.date, java.time.temporal.ChronoUnit.DAYS.between(today, day.date), out, others)
        }
    }

    /**
     * Only whole days are compared. A source that covers part of a day (MET Norway and Bright Sky start at the current
     * hour, a model ends mid-day, MET steps in 6 hours later on) would give a high, low or rain total for fewer hours
     * and look like a disagreement. Its values for that day are left out when it has clearly fewer hours than the
     * best-covered source.
     */
    private fun comparable(day: List<DailySummary>): List<DailySummary> {
        val temps = day.maxOf { it.tempHours }
        val rains = day.maxOf { it.rainHours }
        return day.map { d ->
            val tempOk = d.tempHours >= temps - PARTIAL_DAY_SLACK_HOURS
            val rainOk = d.rainHours >= rains - PARTIAL_DAY_SLACK_HOURS
            if (tempOk && rainOk) d
            else d.copy(
                highC = d.highC.takeIf { tempOk }, lowC = d.lowC.takeIf { tempOk }, maxWindMs = d.maxWindMs.takeIf { tempOk },
                rainMm = d.rainMm.takeIf { rainOk }, maxRainChancePct = d.maxRainChancePct.takeIf { rainOk },
            )
        }
    }

    private fun dayName(date: LocalDate, today: LocalDate, locale: Locale): String = when (date) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
    }
}
