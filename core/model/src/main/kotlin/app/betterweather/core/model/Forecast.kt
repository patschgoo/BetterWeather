package app.betterweather.core.model

import kotlinx.serialization.Serializable

/**
 * One hour of forecast in fixed internal units. Any value a source does not provide is null.
 *
 * Units: temperature °C, precipitation mm, probabilities and cloud cover in percent (0–100),
 * wind speed m/s, wind direction degrees (meteorological, where the wind comes from), time as
 * epoch seconds UTC at the start of the hour.
 *
 * Rain, its probability, gusts and the condition are for the hour that *starts* at [time]: the
 * point at 14:00 holds the rain from 14:00 to 15:00. Sources that report the hour before a time
 * are moved over with [startingHours].
 */
@Serializable
data class HourlyPoint(
    val time: Long,
    val temperatureC: Double? = null,
    val precipitationProbabilityPct: Double? = null,
    val precipitationMm: Double? = null,
    val windSpeedMs: Double? = null,
    val windGustMs: Double? = null,
    val windDirectionDeg: Double? = null,
    val cloudCoverPct: Double? = null,
    val condition: Condition? = null,
)

/**
 * For sources whose rain, rain chance, gusts and condition at a time describe the hour *before* it (Open-Meteo, Bright
 * Sky): moves them one point back, to the hour's start. Temperature, wind and cloud are values at the time itself and
 * stay. The last point has no following one, so it keeps no rain.
 */
fun List<HourlyPoint>.startingHours(): List<HourlyPoint> {
    val byTime = associateBy { it.time }
    return map { p ->
        val next = byTime[p.time + 3600]
        p.copy(
            precipitationProbabilityPct = next?.precipitationProbabilityPct,
            precipitationMm = next?.precipitationMm,
            windGustMs = next?.windGustMs,
            condition = next?.condition ?: p.condition,
        )
    }
}

/**
 * The forecast of one source, e.g. one Open-Meteo model or MET Norway.
 * A provider can return several (Open-Meteo returns one per model).
 */
@Serializable
data class SourceForecast(
    /** Unique id of this line, e.g. "open-meteo:ecmwf_ifs025" or "met-norway". */
    val sourceId: String,
    /** Human label, e.g. "ECMWF" or "MET Norway". */
    val label: String,
    /** Id of the provider that produced it, e.g. "open-meteo". */
    val providerId: String,
    /** When the data was fetched, epoch seconds UTC. */
    val fetchedAt: Long,
    /** Hourly points sorted by time. */
    val hourly: List<HourlyPoint>,
    /** The place's time zone, e.g. "Europe/Lisbon", when the source says (Open-Meteo does). */
    val timeZone: String? = null,
    /**
     * Until when (epoch seconds) this is a local high-detail forecast for the place: a national service's own model
     * in its home area, such as JMA's in Japan or ICON-D2 in Germany. Those hours count [LOCAL_WEIGHT] times in the
     * median. Null: an ordinary source everywhere.
     */
    val localUntil: Long? = null,
    /**
     * How much this source counts at this place, measured: how close its past forecasts came to what a nearby weather
     * station really recorded (see PlaceAccuracy). 1 for the most accurate ones, down to 0.25. When set it replaces
     * the fixed [localUntil] rule for every hour. Null: not measured here, the fixed rule applies.
     */
    val skillWeight: Double? = null,
) {
    /** How much this source's value at [time] counts in the median. */
    fun weightAt(time: Long): Double = skillWeight ?: if (localUntil != null && time < localUntil) LOCAL_WEIGHT else 1.0

    companion object {
        /** A local model's vote in the median counts this many times. The band and the "agree" counts stay one per source. */
        const val LOCAL_WEIGHT = 2.0
    }
}

/**
 * The time zone of the place these forecasts are for, so "today", day and night and clock times are the place's own,
 * not the phone's. Falls back to [fallback] when no source names one.
 */
fun List<SourceForecast>.placeZone(fallback: java.time.ZoneId = java.time.ZoneId.systemDefault()): java.time.ZoneId =
    firstNotNullOfOrNull { f -> f.timeZone?.let { runCatching { java.time.ZoneId.of(it) }.getOrNull() } } ?: fallback

/** The variables the app compares across sources. */
enum class Variable {
    TEMPERATURE,
    PRECIPITATION_PROBABILITY,
    PRECIPITATION,
    WIND_SPEED,
    WIND_GUST,
    WIND_DIRECTION,
    CLOUD_COVER;

    fun of(p: HourlyPoint): Double? = when (this) {
        TEMPERATURE -> p.temperatureC
        PRECIPITATION_PROBABILITY -> p.precipitationProbabilityPct
        PRECIPITATION -> p.precipitationMm
        WIND_SPEED -> p.windSpeedMs
        WIND_GUST -> p.windGustMs
        WIND_DIRECTION -> p.windDirectionDeg
        CLOUD_COVER -> p.cloudCoverPct
    }
}
