package app.betterweather.core.consensus

import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.SourceForecast

/** Every source's point at one hour, with how much each counts in the median (local models count more). */
class HourPoints(val points: List<HourlyPoint>, val weights: List<Double>) {
    /** Median and band of one value over the sources that have it. */
    fun stat(config: ConsensusConfig = ConsensusConfig(), pick: (HourlyPoint) -> Double?): Stat? {
        val values = ArrayList<Double>(points.size)
        val w = ArrayList<Double>(points.size)
        points.forEachIndexed { i, p -> pick(p)?.let { values += it; w += weights[i] } }
        return Stats.of(values, config, w)
    }

    companion object {
        /** Looks up each source's point by hour; build once per set of forecasts. */
        fun index(forecasts: List<SourceForecast>): (Long) -> HourPoints {
            val maps = forecasts.map { f -> f to f.hourly.associateBy { it.time } }
            return { t ->
                val pts = ArrayList<HourlyPoint>(maps.size)
                val ws = ArrayList<Double>(maps.size)
                for ((f, m) in maps) m[t]?.let { pts += it; ws += f.weightAt(t) }
                HourPoints(pts, ws)
            }
        }
    }
}
