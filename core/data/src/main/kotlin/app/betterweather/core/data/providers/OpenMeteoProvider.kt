package app.betterweather.core.data.providers

import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.model.Condition
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.Location
import app.betterweather.core.model.Region
import app.betterweather.core.model.SourceForecast
import app.betterweather.core.model.startingHours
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
    private val models: List<Model> = DEFAULT_MODELS + REGIONAL_MODELS,
    private val forecastDays: Int = 10,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) : WeatherProvider {

    /**
     * One Open-Meteo model. [home] is where it is a local high-detail forecast (a national service's own model in its
     * own country); there its first [localHours] hours count more in the median (null: every hour). With [onlyHome]
     * the model is only asked for inside [home]: a regional model that has no data elsewhere, or a national model
     * that adds little outside its own country.
     */
    data class Model(
        val apiName: String,
        val label: String,
        val home: Region? = null,
        val localHours: Int? = null,
        val onlyHome: Boolean = false,
        val local: Boolean = home != null,
    )

    /** The models asked for at [location]: the global ones and the regional ones whose home it is in. */
    fun modelsFor(location: Location): List<Model> = models.filter { !it.onlyHome || it.home?.contains(location) == true }

    override val id = ID
    override val label = "Open-Meteo"
    override val attribution = "Weather data by Open-Meteo.com, licensed under CC BY 4.0"

    override suspend fun fetch(location: Location): List<SourceForecast> {
        val models = modelsFor(location)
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
        return parse(text, models, location)
    }

    /**
     * Turns an Open-Meteo JSON response into one [SourceForecast] per model. [location], when given, marks the
     * models that are local there. Visible for tests.
     */
    fun parse(body: String, models: List<Model> = this.models, location: Location? = null): List<SourceForecast> {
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
        val shift = hourShift((root["utc_offset_seconds"] as? JsonPrimitive)?.longOrNull ?: 0L)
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
                val t = times[i]?.plus(shift) ?: return@mapNotNull null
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
            val local = location != null && model.local && model.home?.contains(location) == true
            if (points.isEmpty()) null
            else SourceForecast(
                sourceId = "$ID:${model.apiName}",
                label = model.label,
                providerId = ID,
                fetchedAt = fetchedAt,
                hourly = points.sortedBy { it.time }.startingHours(),
                timeZone = zone,
                localUntil = if (!local) null else model.localHours?.let { fetchedAt + it * 3600L } ?: Long.MAX_VALUE,
            )
        }
    }

    companion object {
        const val ID = "open-meteo"

        /**
         * In zones that are not whole hours from UTC (India, Nepal, Adelaide, Newfoundland) Open-Meteo labels its
         * hourly values with the local full hour, e.g. 05:30 UTC, though they are the model's values at a full UTC hour.
         * This is what to add to get back to that hour (checked against the same request in GMT on 2027-01-02: +30 min
         * in Adelaide and Tehran, +45 in Kathmandu, -30 in Newfoundland). Without it no hour matches the other sources.
         */
        internal fun hourShift(utcOffsetSeconds: Long): Long = utcOffsetSeconds % 3600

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

        /**
         * How long the "seamless" models stay high-detail at home: GFS blends in HRRR over the US, ICON has ICON-D2
         * over Germany, Météo-France AROME, UK Met Office UKV, GEM HRDPS over Canada, JMA MSM over Japan. Those
         * nests run about two days ahead; after that it is the same model's global run.
         */
        private const val NEST_HOURS = 48

        /** The global models, asked for everywhere (and the only ones the map grid uses). */
        val DEFAULT_MODELS = listOf(
            Model("ecmwf_ifs025", "ECMWF"),
            Model("gfs_seamless", "GFS", Region.US, NEST_HOURS),
            Model("icon_seamless", "ICON", Region.GERMANY, NEST_HOURS),
            Model("meteofrance_seamless", "Météo-France", Region.FRANCE, NEST_HOURS),
            Model("ukmo_seamless", "UK Met Office", Region.UK_IRELAND, NEST_HOURS),
            Model("gem_seamless", "GEM", Region.CANADA, NEST_HOURS),
            Model("jma_seamless", "JMA", Region.JAPAN, NEST_HOURS),
        )

        /**
         * National models that only cover their own region, each asked for only at home. Checked against the API on
         * 2026-12-17: KMA (Korea), BOM ACCESS (Australia) and GeoSphere AROME (Austria) are listed by Open-Meteo but
         * returned no data, so they are not here yet.
         */
        val REGIONAL_MODELS = listOf(
            Model("ncep_nbm_conus", "NBM (NOAA)", Region.US, onlyHome = true),
            Model("knmi_harmonie_arome_europe", "KNMI Harmonie", Region.BENELUX, onlyHome = true),
            Model("dmi_harmonie_arome_europe", "DMI Harmonie", Region.DENMARK_ICELAND, onlyHome = true),
            Model("meteoswiss_icon_seamless", "MeteoSwiss ICON-CH", Region.SWITZERLAND, onlyHome = true),
            Model("italia_meteo_arpae_icon_2i", "ItaliaMeteo ICON-2I", Region.ITALY, onlyHome = true),
            Model("chmi_aladin_central_europe_2km", "CHMI ALADIN", Region.CZECHIA, onlyHome = true),
            // A global model, no more detailed than ECMWF: China's own view, but it does not count double.
            Model("cma_grapes_global", "CMA GRAPES", Region.CHINA, onlyHome = true, local = false),
        )
    }
}
