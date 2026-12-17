package app.betterweather.core.model

import kotlinx.serialization.Serializable

/**
 * What a weather station near a place really measured in one hour. [time] is the start of the hour (epoch seconds UTC),
 * like [HourlyPoint.time]. [wet]: rain, drizzle or snow fell (from the rain gauge or the reported weather).
 */
@Serializable
data class Observation(
    val time: Long,
    val temperatureC: Double? = null,
    val windSpeedMs: Double? = null,
    val wet: Boolean? = null,
)

/** The station a place's sources are checked against. [kind]: "dwd" (German weather service) or "metar" (an airport). */
@Serializable
data class Station(val name: String, val distanceKm: Double, val kind: String)

/**
 * How one source did at one place over the last days, compared with the station.
 *
 * [tempErrorC] and [windErrorMs] are the average misses of its day-ahead forecasts, [rainRight] the share of hours
 * where it was right about rain or no rain. [ratio] compares its misses with those of the median of all sources over
 * the same hours (below 1: better than the median). [measuring]: fewer than [AccuracyRules.MIN_HOURS] hours to judge
 * by yet, so it counts fully for now. [weight] is how much it counts in the median.
 */
@Serializable
data class SourceScore(
    val sourceId: String,
    val hours: Int,
    val tempErrorC: Double? = null,
    val windErrorMs: Double? = null,
    val rainRight: Double? = null,
    val ratio: Double? = null,
    val weight: Double = 1.0,
    val measuring: Boolean = false,
)

/** Every source's score at one place, worked out at [computedAt] against [station]. */
@Serializable
data class PlaceAccuracy(
    val placeKey: String,
    val computedAt: Long,
    val station: Station? = null,
    val scores: List<SourceScore> = emptyList(),
) {
    /**
     * How much each source counts here. Empty, so the fixed rule stays, unless at least two sources could be judged.
     * A source still being measured, or new here, counts fully ([AccuracyRules.UNKNOWN_WEIGHT]).
     */
    fun weights(): Map<String, Double> =
        if (scores.count { !it.measuring } < 2) emptyMap() else scores.associate { it.sourceId to it.weight }
}

object AccuracyRules {
    /** Days of past forecasts and measurements compared. */
    const val DAYS = 7
    /** Hours with a measurement a source needs before it is judged: three days. */
    const val MIN_HOURS = 72
    /** Weight of a source that isn't judged yet. */
    const val UNKNOWN_WEIGHT = 1.0
    /** The least a source counts, however far off it was. */
    const val MIN_WEIGHT = 0.25
    /** A station further away than this may have other weather; then nothing is measured and the fixed rule stays. */
    const val MAX_STATION_KM = 25.0

    /**
     * Places within about 10 km share one score (and one station), so "where I am" doesn't start over every kilometre.
     */
    fun placeKey(l: Location): String = centre(l).let { "%.1f,%.1f".format(java.util.Locale.ROOT, it.latitude, it.longitude) }

    /** [l] moved to the middle of its ~10 km square: what is sent to look up stations and past forecasts. */
    fun centre(l: Location): Location = l.copy(latitude = Math.round(l.latitude * 10) / 10.0, longitude = Math.round(l.longitude * 10) / 10.0)

    /**
     * From [relative] = best source's ratio / this source's ratio (1 for the best): within about 10% of the best
     * counts fully, then less in a straight line, at least [MIN_WEIGHT].
     */
    fun weightFor(relative: Double): Double = ((relative - 0.4) / 0.5).coerceIn(MIN_WEIGHT, 1.0)
}
