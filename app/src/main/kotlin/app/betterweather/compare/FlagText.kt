package app.betterweather.compare

import app.betterweather.settings.Fmt
import app.betterweather.settings.Translations
import app.betterweather.settings.I18n
import app.betterweather.settings.countWord
import app.betterweather.settings.t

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

    /** The banner's first line in the app's language, e.g. "Models disagree on rain tomorrow". */
    fun title(flag: Disagreement): String = t("Models disagree on %s", short(flag))

    /** Without "Models disagree on", for the "Also:" line: "rain tomorrow", "the high on Friday (3° to 9°)". */
    fun short(flag: Disagreement): String {
        val day = dayWord(flag)
        return when (flag.kind) {
            DisagreementKind.RAIN -> t("rain %s", day)
            DisagreementKind.WIND -> t("wind %s", day)
            DisagreementKind.TEMPERATURE -> {
                val (lo, hi) = flag.rangeC ?: return flag.message.removePrefix("Models disagree on ")
                t(if (flag.aboutHigh) "the high %s (%s to %s)" else "the low %s (%s to %s)", day, Fmt.temp(lo.toDouble()), Fmt.temp(hi.toDouble()))
            }
        }
    }

    private fun dayWord(flag: Disagreement): String = when (flag.daysAhead) {
        0L -> t("today")
        1L -> t("tomorrow")
        else -> {
            val name = flag.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Fmt.locale)
            // "on Thursday" where the language needs a word for it; the table gives "%s" otherwise.
            Translations.of(I18n.now)?.get("on weekday %s")?.let { String.format(Fmt.locale, it, name) } ?: name
        }
    }

    /**
     * For rain: "Eight sources expect 4 to 13 mm, GEM only 0.1 mm." For temperature and wind:
     * the lowest and highest source by name.
     */
    fun detail(flag: Disagreement, day: ConsensusDay, name: (String) -> String, config: ConsensusConfig = ConsensusConfig()): String =
        when (flag.kind) {
            DisagreementKind.RAIN -> rain(day, name, config)
            DisagreementKind.TEMPERATURE -> {
                val high = flag.aboutHigh || flag.message.contains("high")
                val pick = { s: DailySummary -> if (high) s.highC else s.lowC }
                extremes(day, pick, name) { Fmt.temp(it) }
                    ?.let { (lo, hi) -> t(if (high) "Highs range from %s to %s." else "Lows range from %s to %s.", lo, hi) } ?: ""
            }
            DisagreementKind.WIND -> extremes(day, { it.maxWindMs }, name) { Fmt.wind(it) }
                ?.let { (lo, hi) -> t("Strongest wind from %s to %s.", lo, hi) } ?: ""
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
            return t("Rain chance from %s (%s) to %s (%s).", "${lo.maxRainChancePct!!.roundToInt()}%", name(lo.sourceId), "${hi.maxRainChancePct!!.roundToInt()}%", name(hi.sourceId))
        }
        val wetText = t(if (wet.size == 1) "%s expects %s" else "%s expect %s", count(wet.size), range(wet.map { it.rainMm!! }))
        val dryText = if (dry.size == 1) t("%s only %s", name(dry[0].sourceId), mm(dry[0].rainMm!!))
        else t("%s almost none", names(dry.map { name(it.sourceId) }))
        return if (dry.size <= wet.size) "${wetText.cap()}, $dryText." else "${dryText.cap()}, ${if (wet.size == 1) t("%s expects %s", name(wet[0].sourceId), mm(wet[0].rainMm!!)) else wetText}."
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
        return if (mm(lo) == mm(hi)) mm(lo) else t("%s to %s", if (Fmt.rainUnit == "mm") num(lo) else Fmt.rainValue(lo), mm(hi))
    }

    private fun num(v: Double) = if (v >= 1.95) "${v.roundToInt()}" else "%.1f".format(Fmt.locale, v)
    private fun mm(v: Double) = if (Fmt.rainUnit == "mm") "${num(v)} mm" else Fmt.rain(v)

    private fun names(list: List<String>) = if (list.size <= 2) list.joinToString(t(" and ")) else list.dropLast(1).joinToString(", ") + t(" and ") + list.last()

    private fun count(n: Int) = if (n == 1) t("one source") else t("%s sources", countWord(n))
    private fun String.cap() = replaceFirstChar { it.uppercase(Fmt.locale) }
}
