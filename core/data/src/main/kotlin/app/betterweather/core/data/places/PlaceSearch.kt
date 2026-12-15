package app.betterweather.core.data.places

import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.model.Location
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/** One search result: the place, and where it is ("Lisbon District, Portugal") so same-named places can be told apart. */
data class PlaceResult(val location: Location, val detail: String)

/**
 * Finds places by name with Open-Meteo's free geocoding API
 * (https://open-meteo.com/en/docs/geocoding-api). No key and no account; only the typed text is sent.
 */
class PlaceSearch(private val client: HttpClient, private val baseUrl: String = "https://geocoding-api.open-meteo.com") {

    suspend fun search(query: String, count: Int = 8): List<PlaceResult> {
        val q = query.trim()
        // The API needs at least two characters.
        if (q.length < 2) return emptyList()
        val response = client.get("$baseUrl/v1/search") {
            parameter("name", q)
            parameter("count", count)
            parameter("language", Locale.getDefault().language)
            parameter("format", "json")
        }
        if (!response.status.isSuccess()) return emptyList()
        return parse(response.bodyAsText())
    }

    fun parse(body: String): List<PlaceResult> {
        val root = HttpClientFactory.json.parseToJsonElement(body).jsonObject
        val results = root["results"] as? JsonArray ?: return emptyList()
        return results.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            runCatching {
                val name = o["name"]!!.jsonPrimitive.content
                val loc = Location(name, o["latitude"]!!.jsonPrimitive.double, o["longitude"]!!.jsonPrimitive.double,
                    o["country_code"]?.jsonPrimitive?.content)
                val detail = listOfNotNull(o.text("admin1")?.takeIf { it != name }, o.text("country")).joinToString(", ")
                PlaceResult(loc, detail)
            }.getOrNull()
        }
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
}
