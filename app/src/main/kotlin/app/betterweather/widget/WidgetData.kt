package app.betterweather.widget

import android.content.Context
import app.betterweather.compare.CompareViewModel
import app.betterweather.core.data.ForecastRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.ZoneId

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun forecastRepository(): ForecastRepository
    fun radarClient(): app.betterweather.core.data.maps.RadarClient
    fun gridClient(): app.betterweather.core.data.maps.ForecastGridClient
}

/** Where the widgets get their forecast. Uses the shared 30-minute cache, so many widgets cost one download. */
object WidgetData {
    /** Set by tests and previews to skip loading. */
    @Volatile var override: WidgetForecast? = null

    suspend fun load(context: Context, forceRefresh: Boolean = false): WidgetForecast? {
        override?.let { return it }
        return runCatching {
            val repo = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java).forecastRepository()
            // Until favourites exist (a later step), widgets show the same place as the app.
            val location = CompareViewModel.DEFAULT_LOCATION
            val bundle = repo.load(location, forceRefresh = forceRefresh)
            if (bundle.forecasts.isEmpty()) null
            else WidgetForecastBuilder.build(location.name, bundle.forecasts, System.currentTimeMillis() / 1000, ZoneId.systemDefault())
        }.getOrNull()
    }
}
