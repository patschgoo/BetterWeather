package app.betterweather.core.data.cache

import app.betterweather.core.model.SourceForecast
import kotlinx.serialization.Serializable

/** What one provider returned for one place, as stored in the cache. */
@Serializable
data class CachedForecast(
    val providerId: String,
    val locationKey: String,
    /** Epoch seconds UTC. */
    val fetchedAt: Long,
    val forecasts: List<SourceForecast>,
)

/** Stores the last response of each provider for each place. */
interface ForecastCache {
    suspend fun get(providerId: String, locationKey: String): CachedForecast?
    suspend fun put(entry: CachedForecast)
    /** Removes entries fetched before [epochSeconds]. */
    suspend fun deleteOlderThan(epochSeconds: Long)
}
