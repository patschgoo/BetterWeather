package app.betterweather.today

import app.betterweather.settings.t

import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.betterweather.core.data.ForecastRepository
import app.betterweather.core.model.Location
import app.betterweather.places.Places
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId
import app.betterweather.core.model.placeZone
import javax.inject.Inject

data class TodayUiState(
    val location: Location,
    val loading: Boolean = true,
    val data: TodayData? = null,
    /** Source id to label, for the disagreement note. */
    val labels: Map<String, String> = emptyMap(),
    val error: String? = null,
    val zone: ZoneId = ZoneId.systemDefault(),
    /** Official warnings for the place (DWD, Germany only). */
    val warnings: List<app.betterweather.core.data.warnings.Warning> = emptyList(),
    /** What changed since yesterday, for the line in the weather card. */
    val changes: app.betterweather.changes.ChangeView? = null,
)

/** Today shows your place: the first in the Places list. */
@HiltViewModel
class TodayViewModel @Inject constructor(
    private val repository: ForecastRepository,
    private val widgets: app.betterweather.widget.WidgetUpdater,
    private val warningClient: app.betterweather.core.data.warnings.WarningClient,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _state = MutableStateFlow(TodayUiState(Places.home(context)))
    val state: StateFlow<TodayUiState> = _state.asStateFlow()

    /** When the last load started (epoch ms). Before init, which sets it. */
    private var loadedAt = 0L

    init {
        load(force = false)
        viewModelScope.launch {
            Places.changes.collect {
                val home = Places.home(context)
                if (home.cacheKey != _state.value.location.cacheKey) { _state.update { s -> s.copy(location = home, data = null, warnings = emptyList(), changes = null) }; load(force = false) }
            }
        }
        // Switching a source on or off in Settings reloads with the new set.
        viewModelScope.launch {
            app.betterweather.settings.AppSettings.state.map { it.sourcesOff }.distinctUntilChanged().drop(1).collect { load(force = false) }
        }
        viewModelScope.launch { app.betterweather.AppResumed.stale { loadedAt }.collect { load(force = false) } }
    }

    fun refresh() = load(force = true)

    /** The forecast already on the phone, shown until [load] has the new one. Nothing when there is none. */
    private suspend fun showSaved(location: Location) {
        val all = runCatching { repository.cached(location).forecasts }.getOrDefault(emptyList())
        val f = app.betterweather.settings.AppSettings.keep(all)
        if (f.isEmpty()) return
        val zone = all.placeZone()
        val data = runCatching { TodayBuilder.build(location.name, f, System.currentTimeMillis() / 1000, zone, where = location) }.getOrNull() ?: return
        _state.update {
            if (it.data != null || it.location.cacheKey != location.cacheKey) it
            else it.copy(data = data, zone = zone, labels = f.associate { x -> x.sourceId to x.label }, error = null)
        }
    }

    private fun load(force: Boolean) {
        loadedAt = System.currentTimeMillis()
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val s = _state.value
            if (s.data == null) showSaved(s.location)
            val bundle = repository.load(s.location, forceRefresh = force)
            val warnings = warningClient.warnings(s.location.latitude, s.location.longitude, s.location.countryCode)
            if (_state.value.location.cacheKey != s.location.cacheKey) return@launch
            val f = app.betterweather.settings.AppSettings.keep(bundle.forecasts)
            if (f.isNotEmpty()) launch { widgets.update() }
            val zone = bundle.forecasts.placeZone()
            val changes = if (f.isEmpty()) null else runCatching { app.betterweather.changes.ChangeStore.record(context, s.location, f, zone) }.getOrNull()
            _state.update {
                it.copy(
                    loading = false,
                    zone = if (f.isEmpty()) it.zone else zone,
                    warnings = warnings,
                    changes = changes ?: it.changes,
                    data = if (f.isEmpty()) it.data else TodayBuilder.build(s.location.name, f, System.currentTimeMillis() / 1000, zone, where = s.location),
                    labels = f.associate { x -> x.sourceId to x.label },
                    error = if (f.isEmpty()) bundle.failures.firstOrNull()?.message ?: t("No forecast available") else null,
                )
            }
        }
    }
}
