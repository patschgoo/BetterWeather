package app.betterweather.core.consensus

import app.betterweather.core.model.AccuracyRules
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.Observation
import app.betterweather.core.model.SourceScore
import kotlin.math.abs

/**
 * Judges sources by how close their past day-ahead forecasts came to what a station really measured.
 *
 * Every source is compared with the median of all sources over the same hours, not with the others directly: a
 * source that was only logged for the last three days then isn't judged against weeks with harder weather. Its
 * ratio is its misses divided by the median's misses, averaged over temperature, wind and rain (rain: hours where
 * it was wrong about rain or no rain). The lowest ratio is the best source; [AccuracyRules.weightFor] turns each
 * ratio into a weight relative to the best.
 */
object AccuracyScorer {
    /** A forecast hour with at least this much rain counts as wet, the same line the widgets use. */
    const val WET_MM = 0.1

    /**
     * [past]: each source's past day-ahead forecast by hour. [observations]: the station's hours. Sources with fewer
     * than [minHours] measured hours come back as [SourceScore.measuring], weight 1.
     */
    fun score(
        observations: List<Observation>,
        past: Map<String, Map<Long, HourlyPoint>>,
        minHours: Int = AccuracyRules.MIN_HOURS,
    ): List<SourceScore> {
        class Acc {
            var hours = 0
            var tN = 0; var tErr = 0.0; var tRef = 0.0
            var wN = 0; var wErr = 0.0; var wRef = 0.0
            var rN = 0; var rWrong = 0; var rRefWrong = 0
        }
        val acc = past.keys.associateWith { Acc() }
        for (o in observations) {
            val here = past.mapNotNull { (id, m) -> m[o.time]?.let { id to it } }
            if (here.isEmpty()) continue
            val tMed = here.mapNotNull { it.second.temperatureC }.takeIf { it.isNotEmpty() }?.let { Stats.median(it.sorted()) }
            val wMed = here.mapNotNull { it.second.windSpeedMs }.takeIf { it.isNotEmpty() }?.let { Stats.median(it.sorted()) }
            val rMed = here.mapNotNull { it.second.precipitationMm }.takeIf { it.isNotEmpty() }?.let { Stats.median(it.sorted()) >= WET_MM }
            for ((id, p) in here) {
                val a = acc.getValue(id)
                var used = false
                val ot = o.temperatureC; val pt = p.temperatureC
                if (ot != null && pt != null && tMed != null) {
                    a.tN++; a.tErr += abs(pt - ot); a.tRef += abs(tMed - ot); used = true
                }
                val ow = o.windSpeedMs; val pw = p.windSpeedMs
                if (ow != null && pw != null && wMed != null) {
                    a.wN++; a.wErr += abs(pw - ow); a.wRef += abs(wMed - ow); used = true
                }
                val wet = o.wet; val pr = p.precipitationMm
                if (wet != null && pr != null && rMed != null) {
                    a.rN++
                    if ((pr >= WET_MM) != wet) a.rWrong++
                    if (rMed != wet) a.rRefWrong++
                    used = true
                }
                if (used) a.hours++
            }
        }
        val raw = acc.map { (id, a) ->
            val ratios = buildList {
                // A little slack keeps a near-perfect median from turning tiny misses into a huge ratio.
                if (a.tN > 0) add((a.tErr + 0.1 * a.tN) / (a.tRef + 0.1 * a.tN))
                if (a.wN > 0) add((a.wErr + 0.2 * a.wN) / (a.wRef + 0.2 * a.wN))
                if (a.rN > 0) add((a.rWrong + 2.0) / (a.rRefWrong + 2.0))
            }
            val judged = a.hours >= minHours && ratios.isNotEmpty()
            SourceScore(
                sourceId = id,
                hours = a.hours,
                tempErrorC = if (a.tN > 0) a.tErr / a.tN else null,
                windErrorMs = if (a.wN > 0) a.wErr / a.wN else null,
                rainRight = if (a.rN > 0) 1.0 - a.rWrong.toDouble() / a.rN else null,
                ratio = if (judged) ratios.average() else null,
                measuring = !judged,
            )
        }
        val best = raw.mapNotNull { it.ratio }.minOrNull() ?: return raw
        return raw.map { s ->
            s.copy(weight = s.ratio?.let { AccuracyRules.weightFor(best / it) } ?: AccuracyRules.UNKNOWN_WEIGHT)
        }
    }
}
