package app.betterweather.core.data.maps

import app.betterweather.core.data.net.HttpClientFactory
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.time.OffsetDateTime
import java.util.Base64
import java.util.zip.Inflater

/**
 * DWD rain radar through Bright Sky (https://brightsky.dev/docs/#/operations/getRadar).
 * Covers Germany and the edges of its neighbours; elsewhere [covers] is false and the map uses forecasts only.
 */
class RadarClient(private val client: HttpClient, private val baseUrl: String = "https://api.brightsky.dev") {

    fun covers(lat: Double, lon: Double) = lat in 46.5..55.8 && lon in 4.5..16.0

    suspend fun fetch(lat: Double, lon: Double, distanceMetres: Int = 150_000): Radar? {
        if (!covers(lat, lon)) return null
        val response = client.get("$baseUrl/radar") {
            parameter("lat", lat)
            parameter("lon", lon)
            parameter("distance", distanceMetres)
            // The endpoint refuses uncompressed transfers.
            header(HttpHeaders.AcceptEncoding, "gzip")
        }
        if (!response.status.isSuccess()) return null
        return parse(response.bodyAsText())
    }

    /** Reads Bright Sky's default `compressed` format: base64 of zlib-compressed little-endian uint16. */
    fun parse(body: String): Radar? {
        val root = HttpClientFactory.json.parseToJsonElement(body).jsonObject
        val corners = root["geometry"]?.jsonObject?.get("coordinates")?.jsonArray?.map { p ->
            val a = p.jsonArray
            LatLon(a[1].jsonPrimitive.double, a[0].jsonPrimitive.double)
        } ?: return null
        if (corners.size < 4) return null
        val bbox = root["bbox"]?.jsonArray?.map { it.jsonPrimitive.double.toInt() } ?: return null
        val height = bbox[2] - bbox[0] + 1
        val width = bbox[3] - bbox[1] + 1
        // Corners come as north-west, south-west, south-east, north-east.
        val quad = GeoQuad(corners[0], corners[3], corners[2], corners[1])
        val frames = (root["radar"] as? JsonArray ?: return null).mapNotNull { f ->
            val o = f as? JsonObject ?: return@mapNotNull null
            val time = OffsetDateTime.parse(o["timestamp"]!!.jsonPrimitive.content).toEpochSecond()
            val values = decode(o["precipitation_5"]!!.jsonPrimitive.content, width * height) ?: return@mapNotNull null
            RadarFrame(time, width, height, values)
        }.sortedBy { it.time }
        return if (frames.isEmpty()) null else Radar(frames, quad)
    }

    private fun decode(b64: String, count: Int): IntArray? {
        val inflater = Inflater()
        inflater.setInput(Base64.getDecoder().decode(b64))
        val out = ByteArrayOutputStream(count * 2)
        val buf = ByteArray(16 * 1024)
        while (!inflater.finished()) {
            val n = inflater.inflate(buf)
            if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
            out.write(buf, 0, n)
        }
        inflater.end()
        val bytes = out.toByteArray()
        if (bytes.size < count * 2) return null
        return IntArray(count) { i -> (bytes[2 * i].toInt() and 0xFF) or ((bytes[2 * i + 1].toInt() and 0xFF) shl 8) }
    }
}
