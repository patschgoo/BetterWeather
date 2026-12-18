package app.betterweather.core.consensus

import kotlin.math.abs
import kotlin.math.max

/** The columns of the per-day source table that can hold a far-off value. */
enum class OutlierColumn(val kind: DisagreementKind) {
    HIGH(DisagreementKind.TEMPERATURE), LOW(DisagreementKind.TEMPERATURE), RAIN(DisagreementKind.RAIN), WIND(DisagreementKind.WIND);

    fun of(s: DailySummary): Double? = when (this) {
        HIGH -> s.highC
        LOW -> s.lowC
        RAIN -> s.rainMm
        WIND -> s.maxWindMs
    }
}

/** One source's value that is far from where most sources sit. [above]: more than the others, else less. */
data class Outlier(val sourceId: String, val column: OutlierColumn, val value: Double, val above: Boolean)

/**
 * A day with sources far off where that alone is not a disagreement: the rest agree. [others] is the lowest and
 * highest value of the other sources, per column.
 */
data class FarOffDay(
    val date: java.time.LocalDate,
    val daysAhead: Long,
    val outliers: List<Outlier>,
    val others: Map<OutlierColumn, Pair<Double, Double>>,
)

/**
 * Finds the values in a day's table that are far from the rest: at least [ConsensusConfig.outlierFactor] times the
 * typical distance from the median (median absolute deviation, with a floor so identical values don't make every
 * small step stand out) and at least a minimum distance in the column's own unit (2 mm, 3°, 3 m/s).
 * A third or more of the sources on one side is a real split, not an outlier, so then nothing is marked.
 */
object Outliers {
    fun of(day: ConsensusDay, config: ConsensusConfig = ConsensusConfig()): List<Outlier> =
        OutlierColumn.entries.flatMap { of(day.sources, it, config) }

    fun of(sources: List<DailySummary>, column: OutlierColumn, config: ConsensusConfig = ConsensusConfig()): List<Outlier> {
        val values = sources.mapNotNull { s -> column.of(s)?.takeIf { !it.isNaN() }?.let { s.sourceId to it } }
        if (values.size < config.outlierMinSources) return emptyList()
        val median = Stats.median(values.map { it.second }.sorted())
        val mad = Stats.median(values.map { abs(it.second - median) }.sorted())
        val (floor, least) = when (column) {
            OutlierColumn.RAIN -> config.outlierRainFloorMm to config.outlierRainMinMm
            OutlierColumn.HIGH, OutlierColumn.LOW -> config.outlierTempFloorC to config.outlierTempMinC
            OutlierColumn.WIND -> config.outlierWindFloorMs to config.outlierWindMinMs
        }
        val scale = max(mad, floor)
        val far = values.filter { (_, v) -> abs(v - median) >= least && abs(v - median) / scale >= config.outlierFactor }
        if (far.size * 3 > values.size) return emptyList()
        return far.map { (id, v) -> Outlier(id, column, v, v > median) }
    }

    /** The day's sources with their far-off values left out, so a single odd source doesn't count as a disagreement. */
    fun without(sources: List<DailySummary>, outliers: List<Outlier>): List<DailySummary> {
        if (outliers.isEmpty()) return sources
        val by = outliers.groupBy { it.sourceId }
        return sources.map { s ->
            val cols = by[s.sourceId]?.map { it.column }?.toSet() ?: return@map s
            val rainOff = OutlierColumn.RAIN in cols
            s.copy(
                highC = s.highC.takeUnless { OutlierColumn.HIGH in cols },
                lowC = s.lowC.takeUnless { OutlierColumn.LOW in cols },
                rainMm = s.rainMm.takeUnless { rainOff },
                // A source far off on the amount is far off on rain; its chance doesn't decide a split either.
                maxRainChancePct = s.maxRainChancePct.takeUnless { rainOff },
                maxWindMs = s.maxWindMs.takeUnless { OutlierColumn.WIND in cols },
            )
        }
    }
}
