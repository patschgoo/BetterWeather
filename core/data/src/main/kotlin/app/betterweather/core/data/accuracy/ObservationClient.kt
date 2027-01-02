package app.betterweather.core.data.accuracy

import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.model.AccuracyRules
import app.betterweather.core.model.Location
import app.betterweather.core.model.Observation
import app.betterweather.core.model.Station
import app.betterweather.core.model.Units
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One station's measurements over the last days. */
data class StationRecord(val station: Station, val hours: List<Observation>)

/**
 * What really happened near a place: hourly measurements from the closest weather station within
 * [AccuracyRules.MAX_STATION_KM]. In and around Germany that is a DWD station via Bright Sky (with a rain gauge);
 * elsewhere the nearest airport's METAR reports from NOAA's Aviation Weather Center (aviationweather.gov, free, no
 * key, about 30 days back), where rain is read from the reported weather (RA, DZ, SN, ...).
 */
class ObservationClient(
    private val client: HttpClient,
    private val brightSkyUrl: String = "https://api.brightsky.dev",
    private val metarUrl: String = "https://aviationweather.gov",
) {
    /** The last [days] days up to [now], or null when no station is close enough. */
    suspend fun fetch(location: Location, now: Long, days: Int = AccuracyRules.DAYS): StationRecord? {
        val dwd = runCatching { brightSky(location, now, days) }.getOrNull()
        if (dwd != null && dwd.hours.size >= 24) return dwd
        return metar(location, now, days)
    }

    private suspend fun brightSky(location: Location, now: Long, days: Int): StationRecord? {
        val end = Instant.ofEpochSecond(now - now % 3600)
        val response = client.get("$brightSkyUrl/weather") {
            parameter("lat", location.latitude)
            parameter("lon", location.longitude)
            parameter("date", end.minusSeconds(days * 86_400L).toString())
            parameter("last_date", end.toString())
            parameter("tz", "Etc/UTC")
            parameter("units", "dwd")
            parameter("max_dist", (AccuracyRules.MAX_STATION_KM * 1000).toInt())
        }
        if (response.status.value == 404) return null
        if (!response.status.isSuccess()) error("Bright Sky returned HTTP ${response.status.value}")
        return parseBrightSky(response.bodyAsText())
    }

    private suspend fun metar(location: Location, now: Long, days: Int): StationRecord? {
        // About 25 km each way; the API wants south, west, north, east.
        val dLat = AccuracyRules.MAX_STATION_KM / 111.0
        val dLon = dLat / cos(Math.toRadians(location.latitude)).coerceAtLeast(0.2)
        val response = client.get("$metarUrl/api/data/metar") {
            parameter("bbox", listOf(location.latitude - dLat, location.longitude - dLon, location.latitude + dLat, location.longitude + dLon)
                .joinToString(",") { "%.3f".format(java.util.Locale.ROOT, it) })
            parameter("format", "json")
            parameter("hours", days * 24)
        }
        // 204: no station in the box.
        if (response.status.value == 204) return null
        if (!response.status.isSuccess()) error("aviationweather.gov returned HTTP ${response.status.value}")
        return parseMetar(response.bodyAsText(), location, now)
    }

    companion object {
        /** Bright Sky's past hours, from measuring stations only (not its forecast). Visible for tests. */
        fun parseBrightSky(body: String): StationRecord? {
            val doc = HttpClientFactory.json.decodeFromString(BsDoc.serializer(), body)
            val measured = doc.sources.filter { it.observation_type != "forecast" }
            if (measured.isEmpty()) return null
            val ids = measured.map { it.id }.toSet()
            // The station most hours come from (Bright Sky fills gaps from the next ones).
            val mainId = doc.weather.mapNotNull { it.source_id }.filter { it in ids }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            val main = measured.firstOrNull { it.id == mainId } ?: measured.minBy { it.distance ?: Double.MAX_VALUE }
            val hours = doc.weather.filter { it.source_id in ids }.map { w ->
                Observation(
                    time = OffsetDateTime.parse(w.timestamp).toEpochSecond(),
                    temperatureC = w.temperature,
                    windSpeedMs = w.wind_speed?.let(Units::kmhToMs),
                    wet = w.precipitation?.let { it >= 0.1 },
                )
            }.filter { it.temperatureC != null }.distinctBy { it.time }.sortedBy { it.time }.wetFromHourStart()
            if (hours.isEmpty()) return null
            val name = main.station_name ?: "DWD"
            return StationRecord(Station(name, (main.distance ?: 0.0) / 1000.0, "dwd"), hours)
        }

        /**
         * METAR reports of the station closest to [location] within the limit, one per hour: a report at 10:50 counts
         * for 11:00. Visible for tests.
         */
        fun parseMetar(body: String, location: Location, now: Long): StationRecord? {
            if (body.isBlank()) return null
            val all = HttpClientFactory.json.decodeFromString(ListSerializer(Metar.serializer()), body)
                .filter { it.lat != null && it.lon != null && it.obsTime != null && it.obsTime <= now + 3600 }
            val byStation = all.groupBy { it.icaoId }
            val (id, reports) = byStation.entries
                .map { (id, r) -> id to r }
                .filter { (_, r) -> distanceKm(location, r[0].lat!!, r[0].lon!!) <= AccuracyRules.MAX_STATION_KM && r.size >= 24 }
                .minByOrNull { (_, r) -> distanceKm(location, r[0].lat!!, r[0].lon!!) } ?: return null
            val first = reports[0]
            val hours = reports.groupBy { (it.obsTime!! + 1800) / 3600 * 3600 }.map { (hour, rs) ->
                // The routine report closest to the full hour; specials in between are skipped.
                val r = rs.minByOrNull { kotlin.math.abs(it.obsTime!! - hour) }!!
                Observation(
                    time = hour,
                    temperatureC = r.temp,
                    windSpeedMs = r.wspd?.let { it * 0.514444 },
                    wet = isWet(r.wxString),
                )
            }.filter { it.temperatureC != null }.sortedBy { it.time }.wetFromHourStart()
            if (hours.isEmpty()) return null
            val name = first.name?.substringBefore(",")?.trim()?.takeIf { it.isNotEmpty() } ?: id ?: "METAR"
            return StationRecord(Station(name, distanceKm(location, first.lat!!, first.lon!!), "metar"), hours)
        }

        /** Stations report the rain of the hour before; forecasts are kept by the hour's start, so move it back to match. */
        private fun List<Observation>.wetFromHourStart(): List<Observation> {
            val wet = associate { it.time to it.wet }
            return map { it.copy(wet = wet[it.time + 3600]) }
        }

        /** Rain, drizzle, snow and the like falling at the station (not "VC", in the vicinity). No weather group: dry. */
        fun isWet(wx: String?): Boolean {
            if (wx.isNullOrBlank()) return false
            return wx.split(" ").any { g -> !g.startsWith("VC") && WET.any { g.contains(it) } }
        }

        private val WET = listOf("RA", "DZ", "SN", "SG", "PL", "GR", "GS", "UP")

        fun distanceKm(l: Location, lat: Double, lon: Double): Double {
            val p1 = Math.toRadians(l.latitude); val p2 = Math.toRadians(lat)
            val dp = p2 - p1; val dl = Math.toRadians(lon - l.longitude)
            val a = sin(dp / 2).pow(2) + cos(p1) * cos(p2) * sin(dl / 2).pow(2)
            return 2 * 6371.0 * asin(sqrt(a))
        }
    }

    @Suppress("PropertyName")
    @Serializable private class BsDoc(val weather: List<BsW> = emptyList(), val sources: List<BsSource> = emptyList())
    @Suppress("PropertyName")
    @Serializable private class BsW(val timestamp: String, val source_id: Int? = null, val temperature: Double? = null,
        val wind_speed: Double? = null, val precipitation: Double? = null)
    @Suppress("PropertyName")
    @Serializable private class BsSource(val id: Int, val observation_type: String? = null, val station_name: String? = null,
        val distance: Double? = null)
    @Serializable private class Metar(val icaoId: String? = null, val obsTime: Long? = null, val temp: Double? = null,
        val wspd: Double? = null, val wxString: String? = null, val lat: Double? = null, val lon: Double? = null, val name: String? = null)
}
