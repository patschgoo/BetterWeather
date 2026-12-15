package app.betterweather.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Refreshes all widgets once an hour, only with a network connection and not when the battery
 * is low. Widgets in between redraw from the cache, so they cost no extra downloads.
 */
object WidgetRefresh {
    private const val WORK = "widget-refresh"

    val receivers = listOf(
        CircleWidgetReceiver::class.java, RingWidgetReceiver::class.java, PillWidgetReceiver::class.java,
        SquareWidgetReceiver::class.java, RainStripWidgetReceiver::class.java, DayPartsWidgetReceiver::class.java,
        OverviewWidgetReceiver::class.java, BigClockGlassWidgetReceiver::class.java, BigClockClearWidgetReceiver::class.java,
        ClockRainWidgetReceiver::class.java, SlimClockWidgetReceiver::class.java, ClockLineWidgetReceiver::class.java,
    )

    val widgets: List<BetterWeatherWidget> get() = listOf(
        CircleWidget(), RingWidget(), PillWidget(), SquareWidget(), RainStripWidget(), DayPartsWidget(), OverviewWidget(),
        BigClockGlassWidget(), BigClockClearWidget(), ClockRainWidget(), SlimClockWidget(), ClockLineWidget(),
    )

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(1, TimeUnit.HOURS, 15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Stops the hourly work once the last BetterWeather widget is removed. */
    fun cancelIfUnused(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val any = receivers.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
        if (!any) WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    suspend fun updateAll(context: Context) = widgets.forEach { it.updateAll(context) }

    class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            WidgetData.load(applicationContext, forceRefresh = true)
            updateAll(applicationContext)
            return Result.success()
        }
    }
}
