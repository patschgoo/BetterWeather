package app.betterweather.core.consensus

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** Summary of several sources' values for one variable at one time. */
data class Stat(
    val median: Double,
    val mean: Double,
    /** Lower edge of the band: 10th percentile with enough sources, else the minimum. */
    val bandLow: Double,
    /** Upper edge of the band: 90th percentile with enough sources, else the maximum. */
    val bandHigh: Double,
    val min: Double,
    val max: Double,
    val count: Int,
) {
    /** Width of the band, the main "how much do they disagree" number. */
    val spread: Double get() = bandHigh - bandLow
}

object Stats {
    /** Percentile with linear interpolation between closest ranks (the common "R-7" / Excel method). */
    fun percentile(sorted: List<Double>, p: Double): Double {
        require(sorted.isNotEmpty()) { "no values" }
        require(p in 0.0..100.0) { "percentile out of range: $p" }
        if (sorted.size == 1) return sorted[0]
        val rank = p / 100.0 * (sorted.size - 1)
        val lo = floor(rank).toInt()
        val hi = ceil(rank).toInt()
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (rank - lo)
    }

    fun median(sorted: List<Double>): Double = percentile(sorted, 50.0)

    /**
     * Weighted median of values sorted ascending with their weights: the value where half the total weight lies on
     * each side, the midpoint of two values when the halves meet exactly between them. Equal weights give the plain
     * [median].
     */
    fun weightedMedian(sorted: List<Pair<Double, Double>>): Double {
        require(sorted.isNotEmpty()) { "no values" }
        val half = sorted.sumOf { it.second } / 2
        var cum = 0.0
        for (i in sorted.indices) {
            cum += sorted[i].second
            if (abs(cum - half) < 1e-9 && i + 1 < sorted.size) return (sorted[i].first + sorted[i + 1].first) / 2
            if (cum > half) return sorted[i].first
        }
        return sorted.last().first
    }

    /**
     * Returns null when there are no values. NaN values are ignored. [weights], when given, line up with [values]
     * and only change the median (local models count more); the band, minimum, maximum and count stay one per source.
     */
    fun of(values: List<Double>, config: ConsensusConfig = ConsensusConfig(), weights: List<Double>? = null): Stat? {
        val pairs = values.indices.map { it to values[it] }.filter { !it.second.isNaN() }
        val sorted = pairs.map { it.second }.sorted()
        if (sorted.isEmpty()) return null
        val usePercentiles = sorted.size >= config.minSourcesForPercentileBand
        val median = if (weights == null || weights.all { it == 1.0 }) median(sorted)
            else weightedMedian(pairs.map { (i, v) -> v to (weights.getOrNull(i) ?: 1.0) }.sortedBy { it.first })
        return Stat(
            median = median,
            mean = sorted.sum() / sorted.size,
            bandLow = if (usePercentiles) percentile(sorted, config.bandLowPercentile) else sorted.first(),
            bandHigh = if (usePercentiles) percentile(sorted, config.bandHighPercentile) else sorted.last(),
            min = sorted.first(),
            max = sorted.last(),
            count = sorted.size,
        )
    }
}
