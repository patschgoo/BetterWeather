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
import kotlin.math.roundToInt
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

    /**
     * Grid points spread over [box], about [maxPoints] of them, with rows and columns chosen so the
     * cells come out roughly square on the ground (a tall phone screen gets more rows than columns).
     */
    fun gridFor(box: GeoBox, maxPoints: Int = ROWS * COLS): Pair<DoubleArray, DoubleArray> {
        val kmLat = box.latSpan
        val kmLon = box.lonSpan * cos(Math.toRadians(box.center.lat))
        val rows = kotlin.math.sqrt(maxPoints * kmLat / kmLon.coerceAtLeast(1e-6)).roundToInt().coerceIn(3, 12)
        val cols = (maxPoints / rows).coerceIn(3, 12)
        return DoubleArray(rows) { r -> box.north - box.latSpan * r / (rows - 1) } to
            DoubleArray(cols) { c -> box.west + box.lonSpan * c / (cols - 1) }
    }

    /** The grid around a place (widgets, and the map before it knows its screen). */
    suspend fun fetch(lat: Double, lon: Double, hours: Int = 49, variables: List<String> = VARIABLES): ForecastGrid? {
        val (lats, lons) = gridFor(lat, lon)
        return fetch(lats, lons, hours, variables)
    }

    /**
     * The grid over a part of the map, such as what is on screen. Ask only for the [variables] a layer
     * shows: Open-Meteo counts every point and every 10 variables (per model) as a call against its
     * free limits, so all four for 7 models would cost almost three times as much.
     */
    suspend fun fetch(box: GeoBox, hours: Int = 49, variables: List<String> = VARIABLES): ForecastGrid? {
        val (lats, lons) = gridFor(box)
        return fetch(lats, lons, hours, variables)
    }

    /** HTTP status of the last request, so the map can tell a full quota from a broken connection. */
    @Volatile var lastStatus: Int = 0
        private set

    private suspend fun fetch(lats: DoubleArray, lons: DoubleArray, hours: Int, variables: List<String>): ForecastGrid? {
        val points = lats.flatMap { la -> lons.map { lo -> la to lo } }
        val response = client.get("$baseUrl/v1/forecast") {
            parameter("latitude", points.joinToString(",") { "%.4f".format(java.util.Locale.ROOT, it.first) })
            parameter("longitude", points.joinToString(",") { "%.4f".format(java.util.Locale.ROOT, it.second) })
            parameter("hourly", variables.joinToString(","))
            parameter("models", models.joinToString(",") { it.apiName })
            parameter("wind_speed_unit", "kmh")
            parameter("timeformat", "unixtime")
            parameter("timezone", "GMT")
            parameter("past_hours", 1)
            parameter("forecast_hours", hours)
        }
        lastStatus = response.status.value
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
            if (p == 0) modelsWithData = maxOf(t.size, r.size, ws.count { it != null })
            for (i in times.indices) {
                Stats.of(t.mapNotNull { it.getOrNull(i) })?.let { temp[i][p] = it.median }
                // Open-Meteo's rain is the sum of the hour before; the map shows the hour that starts at each step,
                // like the rest of the app. The last step has no later hour and keeps its own.
                Stats.of(r.mapNotNull { it.getOrNull(minOf(i + 1, times.size - 1)) })?.let { rain[i][p] = it.median }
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
        const val TEMPERATURE = "temperature_2m"
        const val RAIN = "precipitation"
        const val WIND_SPEED = "wind_speed_10m"
        const val WIND_DIRECTION = "wind_direction_10m"
        val VARIABLES = listOf(TEMPERATURE, RAIN, WIND_SPEED, WIND_DIRECTION)
    }
}
