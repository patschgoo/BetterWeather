package app.betterweather.widget

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Redraws every placed widget from the cache, e.g. after the app has loaded new forecasts. */
@Singleton
class WidgetUpdater @Inject constructor(@ApplicationContext private val context: Context) {
    suspend fun update() {
        runCatching { WidgetRefresh.updateAll(context) }
    }
}
