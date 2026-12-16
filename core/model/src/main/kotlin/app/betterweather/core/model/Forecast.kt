package app.betterweather.core.model

import kotlinx.serialization.Serializable

/**
 * One hour of forecast in fixed internal units. Any value a source does not provide is null.
 *
 * Units: temperature °C, precipitation mm (sum over the preceding hour), probabilities and
 * cloud cover in percent (0–100), wind speed m/s, wind direction degrees (meteorological,
 * where the wind comes from), time as epoch seconds UTC at the start of the hour.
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
)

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
