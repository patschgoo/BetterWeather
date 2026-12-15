package app.betterweather

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class BetterWeatherApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Robolectric tests run in an en-US phone; they keep the metric defaults so screenshots stay comparable.
        if (android.os.Build.FINGERPRINT != "robolectric") app.betterweather.settings.AppSettings.init(this)
    }
}
