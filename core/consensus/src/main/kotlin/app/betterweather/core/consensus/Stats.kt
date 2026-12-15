package app.betterweather.core.consensus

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

    /** Returns null when there are no values. NaN values are ignored. */
    fun of(values: List<Double>, config: ConsensusConfig = ConsensusConfig()): Stat? {
        val sorted = values.filter { !it.isNaN() }.sorted()
        if (sorted.isEmpty()) return null
        val usePercentiles = sorted.size >= config.minSourcesForPercentileBand
        return Stat(
            median = median(sorted),
            mean = sorted.sum() / sorted.size,
            bandLow = if (usePercentiles) percentile(sorted, config.bandLowPercentile) else sorted.first(),
            bandHigh = if (usePercentiles) percentile(sorted, config.bandHighPercentile) else sorted.last(),
            min = sorted.first(),
            max = sorted.last(),
            count = sorted.size,
        )
    }
}
