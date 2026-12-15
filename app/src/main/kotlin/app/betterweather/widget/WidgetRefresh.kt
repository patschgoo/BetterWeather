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

    // Declared before [receivers], which includes it.
    val radarReceivers = listOf(
        RadarSmallWidgetReceiver::class.java, RadarWideWidgetReceiver::class.java, RadarFramesWidgetReceiver::class.java,
    )

    val receivers = listOf(
        CircleWidgetReceiver::class.java, RingWidgetReceiver::class.java, PillWidgetReceiver::class.java,
        SquareWidgetReceiver::class.java, RainStripWidgetReceiver::class.java, DayPartsWidgetReceiver::class.java,
        OverviewWidgetReceiver::class.java, BigClockGlassWidgetReceiver::class.java, BigClockClearWidgetReceiver::class.java,
        ClockRainWidgetReceiver::class.java, SlimClockWidgetReceiver::class.java, ClockLineWidgetReceiver::class.java,
        WindCircleWidgetReceiver::class.java, WindDialWidgetReceiver::class.java, WindStripWidgetReceiver::class.java,
        MultiPlaceWidgetReceiver::class.java,
    ) + radarReceivers


    val widgets: List<BetterWeatherWidget> get() = listOf(
        CircleWidget(), RingWidget(), PillWidget(), SquareWidget(), RainStripWidget(), DayPartsWidget(), OverviewWidget(),
        BigClockGlassWidget(), BigClockClearWidget(), ClockRainWidget(), SlimClockWidget(), ClockLineWidget(),
        WindCircleWidget(), WindDialWidget(), WindStripWidget(), MultiPlaceWidget(), RadarSmallWidget(), RadarWideWidget(), RadarFramesWidget(),
    )

    /** Refreshes widgets as often as set on the Settings tab (15 minutes is the shortest Android allows). */
    fun schedule(context: Context, policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.KEEP) {
        val minutes = app.betterweather.settings.AppSettings.current.refreshMinutes.toLong().coerceAtLeast(15)
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(minutes, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, policy, request)
    }

    /** After the interval changes in Settings: reschedules, if any widget is placed. */
    fun reschedule(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        if (receivers.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }) schedule(context, ExistingPeriodicWorkPolicy.UPDATE)
    }

    /** Stops the hourly work once the last BetterWeather widget is removed. */
    fun cancelIfUnused(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val any = receivers.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
        if (!any) WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    private const val RADAR = "radar-refresh"

    /** Radar pictures every 15 minutes (the shortest Android allows), while a radar widget is placed. */
    fun scheduleRadar(context: Context) {
        val request = PeriodicWorkRequestBuilder<RadarWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(RADAR, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancelRadarIfUnused(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        if (radarReceivers.none { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }) WorkManager.getInstance(context).cancelUniqueWork(RADAR)
    }

    private fun radarPlaced(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return radarReceivers.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
    }

    class RadarWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            runCatching { RadarPictures.refresh(applicationContext) }
            listOf(RadarSmallWidget(), RadarWideWidget(), RadarFramesWidget()).forEach { it.updateAll(applicationContext) }
            return Result.success()
        }
    }

    /** One refresh as soon as there is a connection, e.g. from a widget's ↻. Replaces a reload already waiting. */
    fun reloadNow(context: Context) {
        val request = androidx.work.OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("$WORK-now", androidx.work.ExistingWorkPolicy.REPLACE, request)
    }

    suspend fun updateAll(context: Context) = widgets.forEach { it.updateAll(context) }

    class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val context = applicationContext
            // A worker may only read the phone's last known position; the app and the place menu get fresh fixes.
            runCatching { app.betterweather.places.Locator.update(context, quick = true) }
            val places = listOfNotNull(app.betterweather.places.Places.here(context)?.location) + app.betterweather.places.Places.favourites(context)
            places.distinctBy { it.cacheKey }.forEach { WidgetData.load(context, app.betterweather.places.ResolvedPlace(it, false), forceRefresh = true) }
            if (radarPlaced(applicationContext)) runCatching { RadarPictures.refresh(applicationContext) }
            updateAll(applicationContext)
            return Result.success()
        }
    }
}

/** The ↻ on a widget: fetch new forecasts (and radar) right away, then redraw. */
class ReloadAction : androidx.glance.appwidget.action.ActionCallback {
    override suspend fun onAction(context: Context, glanceId: androidx.glance.GlanceId, parameters: androidx.glance.action.ActionParameters) {
        WidgetRefresh.reloadNow(context)
    }
}
