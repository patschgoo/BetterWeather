package app.betterweather.widget

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import app.betterweather.places.Places
import app.betterweather.places.ResolvedPlace
import app.betterweather.places.WidgetPlace
import app.betterweather.places.resolve
import app.betterweather.core.data.ForecastRepository
import dagger.hilt.EntryPoint
import kotlinx.coroutines.flow.update
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import app.betterweather.core.model.placeZone

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun forecastRepository(): ForecastRepository
    fun accuracy(): app.betterweather.core.data.accuracy.AccuracyService
    fun radarClient(): app.betterweather.core.data.maps.RadarClient
    fun gridClient(): app.betterweather.core.data.maps.ForecastGridClient
    fun reverseGeocoder(): app.betterweather.core.data.maps.ReverseGeocoder
    fun warningClient(): app.betterweather.core.data.warnings.WarningClient
}

/** Where the widgets get their forecast. Uses the shared 30-minute cache, so many widgets cost one download. */
object WidgetData {
    /** Set by tests and previews to skip loading. */
    @Volatile var override: WidgetForecast? = null

    /** Set by tests to give each place its own forecast (keyed by place name). */
    @Volatile var overrideByPlace: Map<String, WidgetForecast>? = null

    /**
     * The forecast for [place], or the set place when null. With [savedOnly] it is what the phone already has, however
     * old, without waiting for the network; null when that no longer covers the current hour.
     */
    suspend fun load(context: Context, place: ResolvedPlace? = null, forceRefresh: Boolean = false, savedOnly: Boolean = false): WidgetForecast? {
        val p = place ?: ResolvedPlace(Places.home(context), false)
        overrideByPlace?.let { m -> return m[p.location.name]?.let { it.copy(followsYou = it.followsYou || p.followsYou) } }
        override?.let { return it.copy(followsYou = it.followsYou || p.followsYou) }
        return runCatching {
            val entry = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
            val repository = entry.forecastRepository()
            val bundle = if (savedOnly) repository.cached(p.location) else repository.load(p.location, forceRefresh = forceRefresh)
            val warned = !savedOnly && runCatching { entry.warningClient().warnings(p.location.latitude, p.location.longitude, p.location.countryCode).isNotEmpty() }
                .getOrDefault(false)
            val forecasts = app.betterweather.settings.AppSettings.keep(bundle.forecasts)
            if (forecasts.isEmpty()) null
            else {
                val zone = bundle.forecasts.placeZone()
                // Kept for "what changed since yesterday" (notes, Today, Compare and the changes widget).
                val changes = runCatching { app.betterweather.changes.ChangeStore.record(context, p.location, forecasts, zone, keep = !savedOnly) }.getOrNull()
                WidgetForecastBuilder.build(p.location.name, forecasts, System.currentTimeMillis() / 1000, zone, where = p.location)
                    .copy(followsYou = p.followsYou, warning = warned, changes = changes)
                    .takeIf { !savedOnly || it.tempNow != null }
            }
        }.getOrNull()
    }

    /** The place a widget shows, from its own setting. */
    suspend fun placeOf(context: Context, id: GlanceId): ResolvedPlace {
        val prefs = getAppWidgetState<Preferences>(context, PreferencesGlanceStateDefinition, id)
        return WidgetPlace.of(context, prefs[PLACE]).resolve(context)
    }

    /** As [placeOf], or null (the set place) for previews and tests that have no real widget. */
    suspend fun placeOfOrNull(context: Context, id: GlanceId): ResolvedPlace? = runCatching { placeOf(context, id) }.getOrNull()

    fun appWidgetId(context: Context, id: GlanceId): Int =
        runCatching { androidx.glance.appwidget.GlanceAppWidgetManager(context).getAppWidgetId(id) }.getOrDefault(0)

    private val _version = kotlinx.coroutines.flow.MutableStateFlow(0)

    /**
     * Ticks before every redraw request. A widget that is still running (Glance keeps one alive for about 45 seconds
     * after it draws) does not load its data again on a redraw request, so it watches this and reloads itself.
     */
    val version: kotlinx.coroutines.flow.StateFlow<Int> = _version

    fun changed() { _version.value++ }

    /** Loads run here, so one that outlasts a widget's first drawing goes on and still fills the cache. */
    val loads = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    private val _drawn = kotlinx.coroutines.flow.MutableStateFlow(emptySet<Int>())

    /** The widgets drawn since the app's process started, so [WidgetRefresh.DrawWorker] knows which still show Android's spinner. */
    val drawn: kotlinx.coroutines.flow.StateFlow<Set<Int>> = _drawn

    fun drew(widgetId: Int) = _drawn.update { it + widgetId }

    /** Per-widget setting: "gps" or a favourite's key. Several-places widgets keep their ordered list in [PLACES]. */
    val PLACE = stringPreferencesKey("place")
    val PLACES = stringPreferencesKey("places")
}
