package app.betterweather.core.data.accuracy

import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.data.providers.OpenMeteoProvider
import app.betterweather.core.model.AccuracyRules
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.startingHours
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/**
 * What each Open-Meteo model forecast a day ahead for the past days, from Open-Meteo's Previous Runs API: for every
 * past hour, the value from the run made about a day earlier ("_previous_day1"). This lets models be judged right
 * away, without the app having to keep their old forecasts itself.
 */
class PastForecastClient(
    private val client: HttpClient,
    private val baseUrl: String = "https://previous-runs-api.open-meteo.com",
) {
    /** Past forecasts by source id ("open-meteo:<model>") for [days] days up to now. */
    suspend fun fetch(latitude: Double, longitude: Double, models: List<OpenMeteoProvider.Model>, days: Int = AccuracyRules.DAYS): Map<String, Map<Long, HourlyPoint>> {
        if (models.isEmpty()) return emptyMap()
        val response = client.get("$baseUrl/v1/forecast") {
            parameter("latitude", latitude)
            parameter("longitude", longitude)
            parameter("hourly", VARIABLES.joinToString(","))
            parameter("models", models.joinToString(",") { it.apiName })
            parameter("past_days", days)
            parameter("forecast_days", 1)
            parameter("wind_speed_unit", "ms")
            parameter("timeformat", "unixtime")
        }
        if (!response.status.isSuccess()) error("Open-Meteo previous runs returned HTTP ${response.status.value}")
        return parse(response.bodyAsText(), models)
    }

    companion object {
        val VARIABLES = listOf("temperature_2m_previous_day1", "wind_speed_10m_previous_day1", "precipitation_previous_day1")

        /** Visible for tests. */
        fun parse(body: String, models: List<OpenMeteoProvider.Model>): Map<String, Map<Long, HourlyPoint>> {
            val hourly = HttpClientFactory.json.parseToJsonElement(body).jsonObject["hourly"] as? JsonObject ?: return emptyMap()
            val times = (hourly["time"] as? JsonArray)?.map { (it as? JsonPrimitive)?.longOrNull } ?: return emptyMap()
            return models.mapNotNull { m ->
                fun series(v: String) = ((hourly["${v}_${m.apiName}"] ?: if (models.size == 1) hourly[v] else null) as? JsonArray)
                    ?.map { (it as? JsonPrimitive)?.doubleOrNull }
                val t = series(VARIABLES[0]); val w = series(VARIABLES[1]); val r = series(VARIABLES[2])
                val points = times.indices.mapNotNull { i ->
                    val time = times[i] ?: return@mapNotNull null
                    val p = HourlyPoint(time, temperatureC = t?.getOrNull(i), windSpeedMs = w?.getOrNull(i), precipitationMm = r?.getOrNull(i))
                    p.takeIf { it.temperatureC != null || it.windSpeedMs != null || it.precipitationMm != null }
                }
                if (points.isEmpty()) null else "${OpenMeteoProvider.ID}:${m.apiName}" to points.startingHours().associateBy { it.time }
            }.toMap()
        }
    }
}
