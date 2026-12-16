package app.betterweather.core.data.providers

import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.model.Condition
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.Location
import app.betterweather.core.model.SourceForecast
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Open-Meteo forecast API. One request returns several weather models; each model
 * becomes its own [SourceForecast] so it can be drawn as its own line.
 *
 * Docs: https://open-meteo.com/en/docs
 */
class OpenMeteoProvider(
    private val client: HttpClient,
    private val baseUrl: String = "https://api.open-meteo.com",
    private val models: List<Model> = DEFAULT_MODELS,
    private val forecastDays: Int = 10,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) : WeatherProvider {

    data class Model(val apiName: String, val label: String)

    override val id = ID
    override val label = "Open-Meteo"
    override val attribution = "Weather data by Open-Meteo.com, licensed under CC BY 4.0"

    override suspend fun fetch(location: Location): List<SourceForecast> {
        val response = client.get("$baseUrl/v1/forecast") {
            parameter("latitude", location.latitude)
            parameter("longitude", location.longitude)
            parameter("hourly", VARIABLES.joinToString(","))
            parameter("models", models.joinToString(",") { it.apiName })
            parameter("wind_speed_unit", "ms")
            parameter("temperature_unit", "celsius")
            parameter("precipitation_unit", "mm")
            parameter("timeformat", "unixtime")
            // Times stay Unix seconds; "auto" only makes the answer name the place's time zone.
            parameter("timezone", "auto")
            parameter("forecast_days", forecastDays)
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) {
            val reason = runCatching {
                HttpClientFactory.json.parseToJsonElement(text).jsonObject["reason"]?.jsonPrimitive?.content
            }.getOrNull()
            throw ProviderException(id, reason ?: "Open-Meteo returned HTTP ${response.status.value}")
        }
        return parse(text)
    }

    /** Turns an Open-Meteo JSON response into one [SourceForecast] per model. Visible for tests. */
    fun parse(body: String): List<SourceForecast> {
        val root = try {
            HttpClientFactory.json.parseToJsonElement(body).jsonObject
        } catch (e: Exception) {
            throw ProviderException(id, "Open-Meteo sent a response the app could not read", e)
        }
        val hourly = root["hourly"] as? JsonObject
            ?: throw ProviderException(id, "Open-Meteo response has no hourly data")
        val times = (hourly["time"] as? JsonArray)?.map { it.jsonPrimitive.longOrNull }
            ?: throw ProviderException(id, "Open-Meteo response has no time axis")
        val fetchedAt = clock()
        val zone = (root["timezone"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it != "GMT" && it.isNotBlank() }

        return models.mapNotNull { model ->
            // With one model the keys have no suffix; with several they end in "_<model>".
            fun series(variable: String): List<JsonPrimitive?>? {
                val element = hourly["${variable}_${model.apiName}"]
                    ?: if (models.size == 1) hourly[variable] else null
                return (element as? JsonArray)?.map { (it as? JsonPrimitive)?.takeUnless { p -> p is JsonNull } }
            }
            fun doubles(variable: String) = series(variable)?.map { it?.doubleOrNull }

            val temp = doubles("temperature_2m")
            val pop = doubles("precipitation_probability")
            val precip = doubles("precipitation")
            val wind = doubles("wind_speed_10m")
            val gust = doubles("wind_gusts_10m")
            val dir = doubles("wind_direction_10m")
            val cloud = doubles("cloud_cover")
            val code = series("weather_code")?.map { it?.intOrNull }

            val points = times.indices.mapNotNull { i ->
                val t = times[i] ?: return@mapNotNull null
                val p = HourlyPoint(
                    time = t,
                    temperatureC = temp?.getOrNull(i),
                    precipitationProbabilityPct = pop?.getOrNull(i),
                    precipitationMm = precip?.getOrNull(i),
                    windSpeedMs = wind?.getOrNull(i),
                    windGustMs = gust?.getOrNull(i),
                    windDirectionDeg = dir?.getOrNull(i),
                    cloudCoverPct = cloud?.getOrNull(i),
                    condition = Condition.fromWmo(code?.getOrNull(i)),
                )
                // Models end at different horizons; drop hours with no data at all.
                p.takeIf { it.temperatureC != null || it.precipitationMm != null || it.windSpeedMs != null }
            }
            if (points.isEmpty()) null
            else SourceForecast(
                sourceId = "$ID:${model.apiName}",
                label = model.label,
                providerId = ID,
                fetchedAt = fetchedAt,
                hourly = points.sortedBy { it.time },
                timeZone = zone,
            )
        }
    }

    companion object {
        const val ID = "open-meteo"

        val VARIABLES = listOf(
            "temperature_2m",
            "precipitation_probability",
            "precipitation",
            "wind_speed_10m",
            "wind_gusts_10m",
            "wind_direction_10m",
            "cloud_cover",
            "weather_code",
        )

        val DEFAULT_MODELS = listOf(
            Model("ecmwf_ifs025", "ECMWF"),
            Model("gfs_seamless", "GFS"),
            Model("icon_seamless", "ICON"),
            Model("meteofrance_seamless", "Météo-France"),
            Model("ukmo_seamless", "UK Met Office"),
            Model("gem_seamless", "GEM"),
            Model("jma_seamless", "JMA"),
        )
    }
}
