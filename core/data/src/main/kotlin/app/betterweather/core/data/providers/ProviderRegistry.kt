package app.betterweather.core.data.providers

import io.ktor.client.HttpClient

/**
 * The list of every weather source the app knows about.
 * To add a source: write a [WeatherProvider] and add one line here.
 */
object ProviderRegistry {
    fun all(client: HttpClient): List<WeatherProvider> = listOf(
        OpenMeteoProvider(client),
        MetNorwayProvider(client),
        BrightSkyProvider(client),
    )
}
