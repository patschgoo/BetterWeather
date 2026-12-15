package app.betterweather.core.data.providers

import app.betterweather.core.model.Location
import app.betterweather.core.model.SourceForecast

/**
 * One weather data source. Each implementation turns its API's response into
 * [SourceForecast]s in internal units, so nothing downstream knows where data came from.
 */
interface WeatherProvider {
    /** Stable id, e.g. "open-meteo". Used in cache keys and settings. */
    val id: String

    /** Name shown in the app, e.g. "Open-Meteo". */
    val label: String

    /** Licence and credit text the app must show for this source. */
    val attribution: String

    /** Whether this source has data for [location] (Bright Sky only covers Germany). */
    fun covers(location: Location): Boolean = true

    /** Fetches the forecast. Throws [ProviderException] (or an IO error) on failure. */
    suspend fun fetch(location: Location): List<SourceForecast>
}

/** A provider failure with a message that is safe to show to the user. */
class ProviderException(
    val providerId: String,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
