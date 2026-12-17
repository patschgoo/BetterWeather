package app.betterweather.core.data.di

import android.content.Context
import app.betterweather.core.data.ForecastRepository
import app.betterweather.core.data.cache.BetterWeatherDatabase
import app.betterweather.core.data.cache.ForecastCache
import app.betterweather.core.data.cache.RoomForecastCache
import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.data.providers.ProviderRegistry
import app.betterweather.core.data.providers.WeatherProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides @Singleton
    fun httpClient(): HttpClient = HttpClientFactory.create()

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): BetterWeatherDatabase =
        BetterWeatherDatabase.create(context)

    @Provides @Singleton
    fun forecastCache(db: BetterWeatherDatabase): ForecastCache = RoomForecastCache(db.forecastCacheDao())

    @Provides @Singleton
    fun providers(client: HttpClient): List<@JvmSuppressWildcards WeatherProvider> = ProviderRegistry.all(client)

    @Provides @Singleton
    fun radar(client: HttpClient): app.betterweather.core.data.maps.RadarClient = app.betterweather.core.data.maps.RadarClient(client)

    @Provides @Singleton
    fun forecastGrid(client: HttpClient): app.betterweather.core.data.maps.ForecastGridClient = app.betterweather.core.data.maps.ForecastGridClient(client)

    @Provides @Singleton
    fun reverseGeocoder(client: HttpClient): app.betterweather.core.data.maps.ReverseGeocoder = app.betterweather.core.data.maps.ReverseGeocoder(client)

    @Provides @Singleton
    fun warnings(client: HttpClient): app.betterweather.core.data.warnings.WarningClient = app.betterweather.core.data.warnings.WarningClient(client)

    @Provides @Singleton
    fun placeSearch(client: HttpClient): app.betterweather.core.data.places.PlaceSearch = app.betterweather.core.data.places.PlaceSearch(client)

    @Provides @Singleton
    fun accuracy(db: BetterWeatherDatabase, client: HttpClient): app.betterweather.core.data.accuracy.AccuracyService =
        app.betterweather.core.data.accuracy.AccuracyService(
            app.betterweather.core.data.accuracy.RoomAccuracyStore(db.accuracyDao()),
            app.betterweather.core.data.accuracy.ObservationClient(client),
            app.betterweather.core.data.accuracy.PastForecastClient(client),
        )

    @Provides @Singleton
    fun repository(
        providers: List<@JvmSuppressWildcards WeatherProvider>,
        cache: ForecastCache,
        accuracy: app.betterweather.core.data.accuracy.AccuracyService,
    ): ForecastRepository = ForecastRepository(providers, cache, accuracy = accuracy)
}
