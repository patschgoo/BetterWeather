package app.betterweather.compare

import app.betterweather.settings.Fmt

import app.betterweather.core.consensus.ConsensusConfig
import app.betterweather.core.consensus.ConsensusDay
import app.betterweather.core.consensus.DailySummary
import app.betterweather.core.consensus.Disagreement
import app.betterweather.core.consensus.DisagreementKind
import app.betterweather.core.model.Units
import app.betterweather.core.model.WindUnit
import kotlin.math.roundToInt

/** The second line of a disagreement banner, and which table cells it is about. Pure, unit tested. */
object FlagText {

    /**
     * For rain: "Eight sources expect 4 to 13 mm, GEM only 0.1 mm." For temperature and wind:
     * the lowest and highest source by name.
     */
    fun detail(flag: Disagreement, day: ConsensusDay, name: (String) -> String, config: ConsensusConfig = ConsensusConfig()): String =
        when (flag.kind) {
            DisagreementKind.RAIN -> rain(day, name, config)
            DisagreementKind.TEMPERATURE -> {
                val high = flag.message.contains("high")
                val pick = { s: DailySummary -> if (high) s.highC else s.lowC }
                extremes(day, pick, name) { Fmt.temp(it) }
                    ?.let { (lo, hi) -> "${if (high) "Highs" else "Lows"} range from $lo to $hi." } ?: ""
            }
            DisagreementKind.WIND -> extremes(day, { it.maxWindMs }, name) { Fmt.wind(it) }
                ?.let { (lo, hi) -> "Strongest wind from $lo to $hi." } ?: ""
        }

    /** Source ids whose rain total is the minority side of a rain split, to highlight in the table. */
    fun rainOutliers(day: ConsensusDay, config: ConsensusConfig = ConsensusConfig()): Set<String> {
        val wet = day.sources.filter { (it.rainMm ?: return@filter false) >= config.rainWetMm }
        val dry = day.sources.filter { (it.rainMm ?: return@filter false) <= config.rainDryMm }
        if (wet.isEmpty() || dry.isEmpty()) return emptySet()
        return (if (dry.size <= wet.size) dry else wet).map { it.sourceId }.toSet()
    }

    private fun rain(day: ConsensusDay, name: (String) -> String, config: ConsensusConfig): String {
        val wet = day.sources.filter { (it.rainMm ?: return@filter false) >= config.rainWetMm }.sortedBy { it.rainMm }
        val dry = day.sources.filter { (it.rainMm ?: return@filter false) <= config.rainDryMm }.sortedBy { it.rainMm }
        if (wet.isEmpty() || dry.isEmpty()) {
            // Split on rain chance only.
            val chances = day.sources.filter { it.maxRainChancePct != null }.sortedBy { it.maxRainChancePct }
            if (chances.size < 2) return ""
            val lo = chances.first()
            val hi = chances.last()
            return "Rain chance from ${lo.maxRainChancePct!!.roundToInt()}% (${name(lo.sourceId)}) to ${hi.maxRainChancePct!!.roundToInt()}% (${name(hi.sourceId)})."
        }
        val wetText = "${count(wet.size, "source")} ${if (wet.size == 1) "expects" else "expect"} ${range(wet.map { it.rainMm!! })}"
        val dryText = if (dry.size == 1) "${name(dry[0].sourceId)} only ${mm(dry[0].rainMm!!)}"
        else "${names(dry.map { name(it.sourceId) })} almost none"
        return if (dry.size <= wet.size) "${wetText.cap()}, $dryText." else "${dryText.cap()}, ${if (wet.size == 1) name(wet[0].sourceId) + " expects " + mm(wet[0].rainMm!!) else wetText}."
    }

    private fun extremes(day: ConsensusDay, pick: (DailySummary) -> Double?, name: (String) -> String, fmt: (Double) -> String): Pair<String, String>? {
        val withValue = day.sources.filter { pick(it) != null }.sortedBy { pick(it) }
        if (withValue.size < 2) return null
        val lo = withValue.first()
        val hi = withValue.last()
        return "${fmt(pick(lo)!!)} (${name(lo.sourceId)})" to "${fmt(pick(hi)!!)} (${name(hi.sourceId)})"
    }

    private fun range(v: List<Double>): String {
        val lo = v.min()
        val hi = v.max()
        return if (mm(lo) == mm(hi)) mm(lo) else "${if (Fmt.rainUnit == "mm") num(lo) else Fmt.rainValue(lo)} to ${mm(hi)}"
    }

    private fun num(v: Double) = if (v >= 1.95) "${v.roundToInt()}" else "%.1f".format(java.util.Locale.ENGLISH, v)
    private fun mm(v: Double) = if (Fmt.rainUnit == "mm") "${num(v)} mm" else Fmt.rain(v)

    private fun names(list: List<String>) = if (list.size <= 2) list.joinToString(" and ") else list.dropLast(1).joinToString(", ") + " and " + list.last()

    private val words = listOf("no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
    private fun count(n: Int, noun: String) = "${words.getOrNull(n) ?: n.toString()} ${if (n == 1) noun else noun + "s"}"
    private fun String.cap() = replaceFirstChar { it.uppercase() }
}
