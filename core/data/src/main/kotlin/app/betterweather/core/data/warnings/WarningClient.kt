package app.betterweather.core.data.warnings

import app.betterweather.core.data.net.HttpClientFactory
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap

/** One official weather warning, with English and German text. Times are epoch seconds. */
@Serializable
data class Warning(
    val id: String,
    val eventEn: String,
    val eventDe: String,
    val headlineEn: String,
    val headlineDe: String,
    val descriptionEn: String,
    val descriptionDe: String,
    val onset: Long,
    val expires: Long?,
    /** "minor", "moderate", "severe" or "extreme". */
    val severity: String,
) {
    fun event(german: Boolean) = (if (german) eventDe else eventEn).lowercase().replaceFirstChar { it.uppercase() }
    fun description(german: Boolean) = if (german) descriptionDe else descriptionEn
}

/**
 * Official DWD weather warnings for a place, through Bright Sky (https://brightsky.dev/docs/#/operations/getAlerts).
 * Germany only. Answers are kept for 15 minutes per place, so widgets and the app share one request.
 */
class WarningClient(
    private val client: HttpClient,
    private val baseUrl: String = "https://api.brightsky.dev",
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    private data class Kept(val at: Long, val warnings: List<Warning>)
    private val kept = ConcurrentHashMap<String, Kept>()

    /** Bright Sky's warn cells cover Germany; [countryCode] null means "unknown", then the rough box decides. */
    fun covers(lat: Double, lon: Double, countryCode: String?): Boolean =
        if (countryCode != null) countryCode.equals("DE", true) else lat in 47.2..55.1 && lon in 5.8..15.1

    /** Warnings in force now or later, soonest first; empty when none or on any error. */
    suspend fun warnings(lat: Double, lon: Double, countryCode: String? = null): List<Warning> {
        if (!covers(lat, lon, countryCode)) return emptyList()
        val key = "%.2f,%.2f".format(java.util.Locale.ROOT, lat, lon)
        val now = clock()
        kept[key]?.takeIf { now - it.at < 15 * 60 }?.let { return it.warnings.filter { w -> (w.expires ?: Long.MAX_VALUE) > now } }
        val list = runCatching {
            val response = client.get("$baseUrl/alerts") { parameter("lat", lat); parameter("lon", lon) }
            if (!response.status.isSuccess()) error("HTTP ${response.status.value}")
            parse(response.bodyAsText())
        }.getOrElse { return kept[key]?.warnings.orEmpty().filter { w -> (w.expires ?: Long.MAX_VALUE) > now } }
        kept[key] = Kept(now, list)
        return list.filter { (it.expires ?: Long.MAX_VALUE) > now }
    }

    /** Visible for tests. */
    fun parse(body: String): List<Warning> =
        HttpClientFactory.json.decodeFromString(Doc.serializer(), body).alerts
            .filter { it.status == null || it.status == "actual" }
            .map { a ->
                Warning(
                    id = a.alert_id ?: a.id.toString(),
                    eventEn = a.event_en.orEmpty(), eventDe = a.event_de.orEmpty(),
                    headlineEn = a.headline_en.orEmpty(), headlineDe = a.headline_de.orEmpty(),
                    descriptionEn = a.description_en.orEmpty(), descriptionDe = a.description_de.orEmpty(),
                    onset = time(a.onset ?: a.effective) ?: 0L, expires = time(a.expires),
                    severity = a.severity ?: "minor",
                )
            }
            .sortedBy { it.onset }

    private fun time(s: String?) = s?.let { runCatching { OffsetDateTime.parse(it).toEpochSecond() }.getOrNull() }

    @Serializable private class Doc(val alerts: List<A> = emptyList())
    @Suppress("PropertyName")
    @Serializable private class A(
        val id: Long = 0,
        val alert_id: String? = null,
        val effective: String? = null,
        val onset: String? = null,
        val expires: String? = null,
        val severity: String? = null,
        val status: String? = null,
        val event_en: String? = null,
        val event_de: String? = null,
        val headline_en: String? = null,
        val headline_de: String? = null,
        val description_en: String? = null,
        val description_de: String? = null,
    )
}
