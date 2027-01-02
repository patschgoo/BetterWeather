package app.betterweather.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Refreshes all widgets as often as set in Settings. Widgets in between redraw from the cache, so they cost no extra
 * downloads.
 */
object WidgetRefresh {
    private const val WORK = "widget-refresh"

    // Declared before [receivers], which includes it.
    val radarReceivers = listOf(RadarSmartReceiver::class.java)

    val receivers = listOf(
        WeatherWidgetReceiver::class.java, ClockWidgetReceiver::class.java, WindWidgetReceiver::class.java, MultiPlaceWidgetReceiver::class.java,
        ChangesWidgetReceiver::class.java,
    ) + radarReceivers

    val widgets: List<BetterWeatherWidget> get() = listOf(WeatherWidget(), ClockWidget(), WindWidget(), MultiPlaceWidget(), RadarWidgetSmart(), ChangesSmartWidget())

    /**
     * Refreshes widgets as often as set on the Settings tab (15 minutes is the shortest Android allows). Also runs on
     * low battery: one small download costs little, and a widget that stops updating shows wrong weather.
     */
    fun schedule(context: Context, policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.KEEP) {
        val minutes = app.betterweather.settings.AppSettings.current.refreshMinutes.toLong().coerceAtLeast(15)
        // No network needed either: offline, the widgets still redraw from the cache and show how old it is.
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(minutes, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, policy, request)
    }

    /** After the interval changes in Settings, and when the app opens (so older installs get the current rules): reschedules, if any widget is placed. */
    fun reschedule(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        if (receivers.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }) schedule(context, ExistingPeriodicWorkPolicy.UPDATE)
        if (radarPlaced(context)) scheduleRadar(context)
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
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(RADAR, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** New radar pictures right away, after your place changed, if a radar widget is placed. */
    fun reloadRadar(context: Context) {
        if (!radarPlaced(context)) return
        val request = androidx.work.OneTimeWorkRequestBuilder<RadarWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork("$RADAR-now", androidx.work.ExistingWorkPolicy.REPLACE, request)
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
            WidgetData.changed()
            RadarWidgetSmart().updateAll(applicationContext)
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

    private fun placed(context: Context): List<Int> {
        val manager = AppWidgetManager.getInstance(context)
        return receivers.flatMap { manager.getAppWidgetIds(ComponentName(context, it)).toList() }
    }

    /**
     * Makes sure every placed widget gets drawn. After a restart Android shows a spinner in each widget until the app
     * draws it, and Glance gives up for good when the phone ends the app before that. This work is kept by Android, so
     * it runs again until all are drawn.
     */
    fun drawSoon(context: Context) {
        val request = androidx.work.OneTimeWorkRequestBuilder<DrawWorker>()
            .setBackoffCriteria(androidx.work.BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("$WORK-draw", androidx.work.ExistingWorkPolicy.REPLACE, request)
    }

    class DrawWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val ids = placed(applicationContext)
            runCatching { widgets.forEach { it.updateAll(applicationContext) } }
            // Staying here keeps the app running while Glance draws.
            val all = withTimeoutOrNull(30_000) { WidgetData.drawn.first { it.containsAll(ids) } } != null
            return if (all || runAttemptCount >= MAX_DRAW_TRIES) Result.success() else Result.retry()
        }
    }

    private const val MAX_DRAW_TRIES = 5

    /** After a restart: draw the widgets from what is saved, and fetch new forecasts once there is a connection. */
    class BootReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_BOOT_COMPLETED || placed(context).isEmpty()) return
            drawSoon(context)
            schedule(context)
            reloadNow(context)
        }
    }

    suspend fun updateAll(context: Context) {
        WidgetData.changed()
        widgets.forEach { it.updateAll(context) }
    }

    /** [newest]: when an unshown place was last fetched; null for a place a widget shows, which is always refreshed. */
    internal fun needsRefresh(newest: Long?, now: Long) = newest == null || now - newest !in 0 until UNSHOWN_SECONDS

    /** Changes compare with a forecast 20 to 30 hours old, so one every five hours is always there. */
    private const val UNSHOWN_SECONDS = 5 * 3600L

    /** The places the placed widgets show (and your place, which the notes use too), or null when that can't be read. */
    private suspend fun shownPlaces(context: Context): Set<String>? = runCatching {
        val manager = androidx.glance.appwidget.GlanceAppWidgetManager(context)
        val keys = mutableSetOf(app.betterweather.places.Places.home(context).cacheKey)
        widgets.forEach { w ->
            manager.getGlanceIds(w.javaClass).forEach { id ->
                if (w is MultiPlaceWidget) keys += w.placesOf(context, id).map { it.location.cacheKey }
                else keys += WidgetData.placeOf(context, id).location.cacheKey
            }
        }
        keys
    }.getOrNull()

    class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val context = applicationContext
            // A worker may only read the phone's last known position; the app and the place menu get fresh fixes.
            runCatching { app.betterweather.places.Locator.update(context, quick = true) }
            val places = listOfNotNull(app.betterweather.places.Places.here(context)?.location) + app.betterweather.places.Places.favourites(context)
            val repository = dagger.hilt.android.EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java).forecastRepository()
            val shown = shownPlaces(context)
            val now = System.currentTimeMillis() / 1000
            places.distinctBy { it.cacheKey }.forEach { place ->
                // Places no widget shows only need a forecast now and then, to have yesterday's to compare with.
                val newest = if (shown == null || place.cacheKey in shown) null
                    else runCatching { repository.cached(place).forecasts.maxOfOrNull { it.fetchedAt } }.getOrNull()
                if (needsRefresh(newest, now)) WidgetData.load(context, app.betterweather.places.ResolvedPlace(place, false), forceRefresh = true)
            }
            runCatching { repository.prune() }
            runCatching { app.betterweather.changes.ChangeStore.prune(context) }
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
