package app.betterweather.core.data.providers

import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.model.Condition
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.Location
import app.betterweather.core.model.SourceForecast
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
 * Docs: https://brightsky.dev/docs/ . Only queried for places in or near Germany.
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

    /** Germany, plus places just across the border (DWD's MOSMIX stations still cover them well). */
    override fun covers(location: Location): Boolean {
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
        }
        if (!response.status.isSuccess()) {
            throw ProviderException(id, "Bright Sky returned HTTP ${response.status.value}")
        }
        return parse(response.bodyAsText())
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
        }.filter { it.temperatureC != null || it.precipitationMm != null }.sortedBy { it.time }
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
