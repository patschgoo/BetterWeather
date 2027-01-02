package app.betterweather.core.data.providers

import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.model.Condition
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.Location
import app.betterweather.core.model.Region
import app.betterweather.core.model.SourceForecast
import app.betterweather.core.model.startingHours
import app.betterweather.core.model.Units
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime

/**
 * Bright Sky, a free JSON API for Deutscher Wetterdienst (DWD) open data.
 * Docs: https://brightsky.dev/docs/ . Uses the nearest DWD forecast station, in Germany or abroad.
 */
class BrightSkyProvider(
    private val client: HttpClient,
    private val baseUrl: String = "https://api.brightsky.dev",
    private val forecastDays: Int = 10,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) : WeatherProvider {

    override val id = ID
    override val label = "DWD (Bright Sky)"
    override val attribution = "Weather data from Deutscher Wetterdienst (DWD) via Bright Sky"

    /**
     * DWD's MOSMIX forecasts are made for about 5,400 weather stations around the world, densest in Germany.
     * Every place is tried; [fetch] answers with nothing when no station is close enough or its forecast lacks rain.
     */
    override fun covers(location: Location): Boolean = true

    /** Germany and the border areas, where the station network is dense enough to search up to 50 km away. */
    internal fun nearGermany(location: Location): Boolean {
        val cc = location.countryCode?.uppercase()
        if (cc == "DE") return true
        if (cc != null && cc !in NEIGHBOURS) return false
        return location.latitude in 47.0..55.3 && location.longitude in 5.5..15.3
    }

    override suspend fun fetch(location: Location): List<SourceForecast> {
        val now = clock()
        val start = Instant.ofEpochSecond(now - now % 3600)
        val response = client.get("$baseUrl/weather") {
            parameter("lat", location.latitude)
            parameter("lon", location.longitude)
            parameter("date", start.toString())
            parameter("last_date", start.plusSeconds(forecastDays * 86_400L).toString())
            parameter("tz", "Etc/UTC")
            parameter("units", "dwd")
            parameter("max_dist", if (nearGermany(location)) NEAR_DISTANCE_M else FAR_DISTANCE_M)
        }
        // 404: no station within reach. That is "no coverage here", not an error to show.
        if (response.status.value == 404) return emptyList()
        if (!response.status.isSuccess()) {
            throw ProviderException(id, "Bright Sky returned HTTP ${response.status.value}")
        }
        val forecasts = parse(response.bodyAsText())
        // Some stations abroad (New York, Sydney, Reykjavik) have no rain amounts at all. Half a forecast would
        // look like a dry source disagreeing with everyone, so such a station is left out.
        val kept = forecasts.filter { f -> f.hourly.count { it.precipitationMm != null } * 2 >= f.hourly.size }
        // In Germany this is DWD's own forecast for a nearby station: a local source for every hour.
        return if (Region.GERMANY.contains(location)) kept.map { it.copy(localUntil = Long.MAX_VALUE) } else kept
    }

    /** Visible for tests. */
    fun parse(body: String): List<SourceForecast> {
        val doc = try {
            HttpClientFactory.json.decodeFromString(Doc.serializer(), body)
        } catch (e: Exception) {
            throw ProviderException(id, "Bright Sky sent a response the app could not read", e)
        }
        val points = doc.weather.map { w ->
            HourlyPoint(
                time = OffsetDateTime.parse(w.timestamp).toEpochSecond(),
                temperatureC = w.temperature,
                precipitationProbabilityPct = w.precipitation_probability,
                precipitationMm = w.precipitation,
                windSpeedMs = w.wind_speed?.let(Units::kmhToMs),
                windGustMs = w.wind_gust_speed?.let(Units::kmhToMs),
                windDirectionDeg = w.wind_direction,
                cloudCoverPct = w.cloud_cover,
                condition = conditionFrom(w.icon, w.condition),
            )
        }.filter { it.temperatureC != null || it.precipitationMm != null }.sortedBy { it.time }.startingHours()
        if (points.isEmpty()) throw ProviderException(id, "Bright Sky has no forecast for this place")
        return listOf(SourceForecast(sourceId = ID, label = label, providerId = ID, fetchedAt = clock(), hourly = points))
    }

    @Serializable private class Doc(val weather: List<W> = emptyList())
    @Suppress("PropertyName")
    @Serializable private class W(
        val timestamp: String,
        val temperature: Double? = null,
        val precipitation: Double? = null,
        val precipitation_probability: Double? = null,
        val wind_speed: Double? = null,
        val wind_gust_speed: Double? = null,
        val wind_direction: Double? = null,
        val cloud_cover: Double? = null,
        val condition: String? = null,
        val icon: String? = null,
    )

    companion object {
        const val ID = "bright-sky"
        private val NEIGHBOURS = setOf("AT", "CH", "LU", "NL", "BE", "DK", "PL", "CZ", "FR")
        /** How far away a station may be: Bright Sky's default near Germany, closer abroad where a station far off may sit in another climate. */
        const val NEAR_DISTANCE_M = 50_000
        const val FAR_DISTANCE_M = 25_000

        fun conditionFrom(icon: String?, condition: String?): Condition? = when (condition) {
            "thunderstorm" -> Condition.THUNDERSTORM
            "snow" -> Condition.SNOW
            "sleet", "hail" -> Condition.SLEET
            "rain" -> Condition.RAIN
            "fog" -> Condition.FOG
            else -> when (icon) {
                "clear-day", "clear-night" -> Condition.CLEAR
                "partly-cloudy-day", "partly-cloudy-night" -> Condition.PARTLY_CLOUDY
                "cloudy" -> Condition.CLOUDY
                "fog" -> Condition.FOG
                "wind" -> Condition.CLOUDY
                "rain" -> Condition.RAIN
                "sleet" -> Condition.SLEET
                "snow" -> Condition.SNOW
                "hail" -> Condition.SLEET
                "thunderstorm" -> Condition.THUNDERSTORM
                else -> null
            }
        }
    }
}
