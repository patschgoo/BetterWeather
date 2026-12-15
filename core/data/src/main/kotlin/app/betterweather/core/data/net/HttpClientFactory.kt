package app.betterweather.core.data.net

import app.betterweather.core.data.BuildConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

object HttpClientFactory {
    /**
     * Identifies the app to weather services. MET Norway's terms require a User-Agent
     * that names the app and a way to contact its maintainer.
     */
    val USER_AGENT = "BetterWeather/${BuildConfig.VERSION_NAME} github.com/patschgoo/BetterWeather"

    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    fun create(): HttpClient = HttpClient(OkHttp) {
        expectSuccess = false
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            requestTimeoutMillis = 20_000
            connectTimeoutMillis = 10_000
        }
        defaultRequest { headers.append(HttpHeaders.UserAgent, USER_AGENT) }
    }
}
