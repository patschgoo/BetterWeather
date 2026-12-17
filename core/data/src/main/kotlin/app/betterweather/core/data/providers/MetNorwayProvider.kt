package app.betterweather.core.data.providers

import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.model.Condition
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.Location
import app.betterweather.core.model.Region
import app.betterweather.core.model.SourceForecast
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

/**
 * MET Norway Locationforecast 2.0 ("complete"). Docs: https://api.met.no/weatherapi/locationforecast/2.0/documentation
 *
 * Terms followed here: the app's identifying User-Agent (set by [HttpClientFactory]),
 * coordinates rounded to 4 decimals (done by the repository), no request before the
 * `Expires` time, and `If-Modified-Since` on repeat requests (a 304 reuses the last data).
 */
class MetNorwayProvider(
    private val client: HttpClient,
    private val baseUrl: String = "https://api.met.no",
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) : WeatherProvider {

    override val id = ID
    override val label = "MET Norway"
    override val attribution = "Weather data from MET Norway (api.met.no), licensed under CC BY 4.0"

    private data class Remembered(val forecasts: List<SourceForecast>, val lastModified: String?, val expiresAt: Long?)
    private val remembered = ConcurrentHashMap<String, Remembered>()

    /**
     * In the Nordic countries MET's answer is its own MET Nordic forecast (about 1 km, corrected with weather stations)
     * for the first days, so there it counts as a local model.
     */
    override suspend fun fetch(location: Location): List<SourceForecast> {
        val forecasts = fetchForecast(location)
        if (!Region.NORDIC.contains(location)) return forecasts
        return forecasts.map { it.copy(localUntil = it.fetchedAt + NORDIC_HOURS * 3600L) }
    }

    private suspend fun fetchForecast(location: Location): List<SourceForecast> {
        val key = location.cacheKey
        val previous = remembered[key]
        val now = clock()
        if (previous != null && previous.expiresAt != null && now < previous.expiresAt) return previous.forecasts

        val response = client.get("$baseUrl/weatherapi/locationforecast/2.0/complete") {
            parameter("lat", location.latitude)
            parameter("lon", location.longitude)
            previous?.lastModified?.let { header(HttpHeaders.IfModifiedSince, it) }
        }
        val expiresAt = response.headers[HttpHeaders.Expires]?.let(::parseHttpDate)
        if (response.status == HttpStatusCode.NotModified && previous != null) {
            remembered[key] = previous.copy(expiresAt = expiresAt)
            return previous.forecasts
        }
        if (!response.status.isSuccess()) {
            val msg = when (response.status.value) {
                403 -> "MET Norway refused the request (403)"
                429 -> "MET Norway is rate limiting requests, try again later"
                else -> "MET Norway returned HTTP ${response.status.value}"
            }
            throw ProviderException(id, msg)
        }
        val forecasts = parse(response.bodyAsText())
        remembered[key] = Remembered(forecasts, response.headers[HttpHeaders.LastModified], expiresAt)
        return forecasts
    }

    /** Visible for tests. */
    fun parse(body: String): List<SourceForecast> {
        val doc = try {
            HttpClientFactory.json.decodeFromString(Doc.serializer(), body)
        } catch (e: Exception) {
            throw ProviderException(id, "MET Norway sent a response the app could not read", e)
        }
        val points = sortedMapOf<Long, HourlyPoint>()
        for (step in doc.properties.timeseries) {
            val t = Instant.parse(step.time).epochSecond
            val i = step.data.instant.details
            val one = step.data.next_1_hours
            val six = step.data.next_6_hours
            val base = points[t] ?: HourlyPoint(time = t)
            points[t] = base.copy(
                temperatureC = i.air_temperature,
                windSpeedMs = i.wind_speed,
                windGustMs = i.wind_speed_of_gust,
                windDirectionDeg = i.wind_from_direction,
                cloudCoverPct = i.cloud_area_fraction,
                condition = conditionFromSymbol((one ?: six)?.summary?.symbol_code),
                precipitationProbabilityPct = (one ?: six)?.details?.probability_of_precipitation,
            )
            if (one != null) {
                // MET gives rain for the hour *after* t; the app stores the hour *before* the point's time.
                val end = t + 3600
                val amount = one.details?.precipitation_amount
                points[end] = (points[end] ?: HourlyPoint(time = end)).copy(precipitationMm = amount)
            } else if (six != null) {
                // Beyond about 2.5 days MET steps in 6 hours: spread the total evenly over the
                // six hours after t, so daily totals stay right.
                val perHour = six.details?.precipitation_amount?.div(6.0)
                for (h in 1..6) {
                    val end = t + h * 3600L
                    val existing = points[end]
                    if (existing?.precipitationMm == null) {
                        points[end] = (existing ?: HourlyPoint(time = end)).copy(precipitationMm = perHour)
                    }
                }
            }
        }
        val hourly = points.values.filter { it.temperatureC != null || it.precipitationMm != null }
        if (hourly.isEmpty()) throw ProviderException(id, "MET Norway response has no forecast data")
        return listOf(
            SourceForecast(sourceId = ID, label = label, providerId = ID, fetchedAt = clock(), hourly = hourly),
        )
    }

    @Suppress("PropertyName")
    @Serializable private class Doc(val properties: Props)
    @Serializable private class Props(val timeseries: List<Step> = emptyList())
    @Serializable private class Step(val time: String, val data: Data)
    @Suppress("PropertyName")
    @Serializable private class Data(val instant: InstantData, val next_1_hours: Period? = null, val next_6_hours: Period? = null)
    @Serializable private class InstantData(val details: Details)
    @Suppress("PropertyName")
    @Serializable private class Details(
        val air_temperature: Double? = null,
        val wind_speed: Double? = null,
        val wind_speed_of_gust: Double? = null,
        val wind_from_direction: Double? = null,
        val cloud_area_fraction: Double? = null,
    )
    @Serializable private class Period(val summary: Summary? = null, val details: PeriodDetails? = null)
    @Suppress("PropertyName")
    @Serializable private class Summary(val symbol_code: String? = null)
    @Suppress("PropertyName")
    @Serializable private class PeriodDetails(val precipitation_amount: Double? = null, val probability_of_precipitation: Double? = null)

    companion object {
        const val ID = "met-norway"

        /** MET Nordic's detailed hours, about the first two days. */
        private const val NORDIC_HOURS = 48

        private fun parseHttpDate(value: String): Long? =
            runCatching { ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond() }.getOrNull()

        /** Maps a MET Norway symbol code such as "lightrainshowers_day" to a [Condition]. */
        fun conditionFromSymbol(code: String?): Condition? {
            if (code == null) return null
            val c = code.substringBefore('_')
            return when {
                "thunder" in c -> Condition.THUNDERSTORM
                "sleet" in c -> Condition.SLEET
                "snow" in c -> Condition.SNOW
                "showers" in c -> Condition.SHOWERS
                c == "heavyrain" -> Condition.HEAVY_RAIN
                c == "lightrain" -> Condition.DRIZZLE
                c == "rain" -> Condition.RAIN
                c == "fog" -> Condition.FOG
                c == "cloudy" -> Condition.CLOUDY
                c == "partlycloudy" || c == "fair" -> Condition.PARTLY_CLOUDY
                c == "clearsky" -> Condition.CLEAR
                else -> null
            }
        }
    }
}
