package app.betterweather.core.model

import kotlinx.serialization.Serializable
import kotlin.math.roundToLong

/** A place to forecast for. Coordinates are WGS84 decimal degrees. */
@Serializable
data class Location(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    /** ISO 3166-1 alpha-2 code, e.g. "DE", when known. */
    val countryCode: String? = null,
) {
    init {
        require(latitude in -90.0..90.0) { "latitude out of range: $latitude" }
        require(longitude in -180.0..180.0) { "longitude out of range: $longitude" }
    }

    /** Coordinates rounded to [decimals] places, as MET Norway's terms ask for (4). */
    fun rounded(decimals: Int = 4): Location {
        val f = Math.pow(10.0, decimals.toDouble())
        return copy(
            latitude = (latitude * f).roundToLong() / f,
            longitude = (longitude * f).roundToLong() / f,
        )
    }

    /** Stable key for caching: same place within ~11 m gives the same key. */
    val cacheKey: String
        get() = rounded(4).let { "%.4f,%.4f".format(java.util.Locale.ROOT, it.latitude, it.longitude) }
}
