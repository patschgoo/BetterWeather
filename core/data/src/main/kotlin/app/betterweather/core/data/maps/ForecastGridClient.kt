package app.betterweather.core.data.maps

import app.betterweather.core.consensus.Stats
import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.data.providers.OpenMeteoProvider
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Temperature, rain and wind for the map: the Open-Meteo models on a grid around a place,
 * reduced to their median per point and hour (wind direction as the average wind vector).
 */
class ForecastGridClient(
    private val client: HttpClient,
    private val baseUrl: String = "https://api.open-meteo.com",
    private val models: List<OpenMeteoProvider.Model> = OpenMeteoProvider.DEFAULT_MODELS,
) {
    /** The grid points: [rows] × [cols] spanning ±[halfLat] and ±[halfLon] degrees, north row first. */
    fun gridFor(lat: Double, lon: Double, rows: Int = ROWS, cols: Int = COLS, halfLat: Double = HALF_LAT, halfLon: Double = HALF_LON) =
        DoubleArray(rows) { r -> lat + halfLat - 2 * halfLat * r / (rows - 1) } to
            DoubleArray(cols) { c -> lon - halfLon + 2 * halfLon * c / (cols - 1) }

    suspend fun fetch(lat: Double, lon: Double, hours: Int = 49): ForecastGrid? {
        val (lats, lons) = gridFor(lat, lon)
        val points = lats.flatMap { la -> lons.map { lo -> la to lo } }
        val response = client.get("$baseUrl/v1/forecast") {
            parameter("latitude", points.joinToString(",") { "%.4f".format(java.util.Locale.ROOT, it.first) })
            parameter("longitude", points.joinToString(",") { "%.4f".format(java.util.Locale.ROOT, it.second) })
            parameter("hourly", VARIABLES.joinToString(","))
            parameter("models", models.joinToString(",") { it.apiName })
            parameter("wind_speed_unit", "kmh")
            parameter("timeformat", "unixtime")
            parameter("timezone", "GMT")
            parameter("past_hours", 1)
            parameter("forecast_hours", hours)
        }
        if (!response.status.isSuccess()) return null
        return parse(response.bodyAsText(), lats, lons)
    }

    /** Reads a multi-location, multi-model response (a JSON array, one object per point in row order). */
    fun parse(body: String, lats: DoubleArray, lons: DoubleArray): ForecastGrid? {
        val root = HttpClientFactory.json.parseToJsonElement(body)
        val locations = (root as? JsonArray)?.map { it.jsonObject } ?: listOf(root.jsonObject)
        if (locations.size != lats.size * lons.size) return null
        val hourlies = locations.map { it["hourly"] as? JsonObject ?: return null }
        val times = (hourlies[0]["time"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.longOrNull } ?: return null
        val n = lats.size * lons.size

        fun series(h: JsonObject, variable: String, model: String): List<Double?>? {
            val e: JsonElement = h["${variable}_$model"] ?: (if (models.size == 1) h[variable] else null) ?: return null
            return (e as? JsonArray)?.map { (it as? JsonPrimitive)?.doubleOrNull }
        }

        val temp = List(times.size) { DoubleArray(n) { Double.NaN } }
        val rain = List(times.size) { DoubleArray(n) { Double.NaN } }
        val wind = List(times.size) { DoubleArray(n) { Double.NaN } }
        val dir = List(times.size) { DoubleArray(n) { Double.NaN } }
        var modelsWithData = 0
        hourlies.forEachIndexed { p, h ->
            val t = models.mapNotNull { series(h, "temperature_2m", it.apiName) }
            val r = models.mapNotNull { series(h, "precipitation", it.apiName) }
            val ws = models.map { series(h, "wind_speed_10m", it.apiName) }
            val wd = models.map { series(h, "wind_direction_10m", it.apiName) }
            if (p == 0) modelsWithData = t.size
            for (i in times.indices) {
                Stats.of(t.mapNotNull { it.getOrNull(i) })?.let { temp[i][p] = it.median }
                Stats.of(r.mapNotNull { it.getOrNull(i) })?.let { rain[i][p] = it.median }
                Stats.of(ws.mapNotNull { it?.getOrNull(i) })?.let { wind[i][p] = it.median }
                // Average the wind as vectors so 350° and 10° give 0°, not 180°.
                var u = 0.0; var v = 0.0
                for (m in models.indices) {
                    val s = ws[m]?.getOrNull(i) ?: continue
                    val d = wd[m]?.getOrNull(i) ?: continue
                    u += s * sin(Math.toRadians(d)); v += s * cos(Math.toRadians(d))
                }
                if (u != 0.0 || v != 0.0) dir[i][p] = (Math.toDegrees(atan2(u, v)) + 360) % 360
            }
        }
        // Fill points a model set left empty from their neighbours' average, so the picture has no holes.
        listOf(temp, rain, wind, dir).forEach { field -> field.forEach { fillGaps(it, lats.size, lons.size) } }
        return ForecastGrid(times, lats, lons, temp, rain, wind, dir, modelsWithData)
    }

    private fun fillGaps(a: DoubleArray, rows: Int, cols: Int) {
        if (a.none { it.isNaN() }) return
        val mean = a.filter { !it.isNaN() }.average().takeIf { !it.isNaN() } ?: 0.0
        for (i in a.indices) if (a[i].isNaN()) a[i] = mean
    }

    companion object {
        const val ROWS = 7
        const val COLS = 7
        const val HALF_LAT = 1.5
        const val HALF_LON = 2.2
        val VARIABLES = listOf("temperature_2m", "precipitation", "wind_speed_10m", "wind_direction_10m")
    }
}
