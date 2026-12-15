package app.betterweather.core.data.maps

import app.betterweather.core.data.net.HttpClientFactory
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Names the town at a position with OpenStreetMap's Nominatim (https://nominatim.org/release-docs/latest/api/Reverse/).
 * Only coordinates rounded to about 1 km are sent; calls happen at most hourly, within Nominatim's usage policy.
 */
class ReverseGeocoder(private val client: HttpClient, private val baseUrl: String = "https://nominatim.openstreetmap.org") {

    suspend fun townAt(lat: Double, lon: Double): String? {
        val response = client.get("$baseUrl/reverse") {
            parameter("format", "jsonv2")
            parameter("lat", round(lat))
            parameter("lon", round(lon))
            parameter("zoom", 10)
            parameter("accept-language", Locale.getDefault().toLanguageTag())
        }
        if (!response.status.isSuccess()) return null
        return parse(response.bodyAsText())
    }

    /** The town, city or village name, else the place's own name. */
    fun parse(body: String): String? {
        val root = HttpClientFactory.json.parseToJsonElement(body).jsonObject
        val address = root["address"] as? JsonObject
        val keys = listOf("city", "town", "village", "municipality", "suburb", "county")
        val name = keys.firstNotNullOfOrNull { address?.get(it)?.jsonPrimitive?.content } ?: root["name"]?.jsonPrimitive?.content
        // "Garching bei München" reads better on a widget as "Garching".
        return name?.substringBefore(" bei ")?.substringBefore(" an der ")?.trim()?.takeIf { it.isNotEmpty() }
    }

    companion object {
        /** Two decimals: about 1 km, enough for the weather and no closer to where someone is. */
        fun round(v: Double): Double = (v * 100).roundToLong() / 100.0
    }
}
