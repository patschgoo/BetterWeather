package app.betterweather.map

import app.betterweather.settings.t

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.betterweather.core.data.maps.ForecastGridClient
import app.betterweather.core.data.maps.GeoBox
import app.betterweather.core.data.maps.RadarClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.betterweather.core.model.Location
import javax.inject.Inject

@HiltViewModel
class MapViewModel @Inject constructor(
    private val radarClient: RadarClient,
    private val gridClient: ForecastGridClient,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
) : ViewModel() {

    private val _state = MutableStateFlow(MapUiState(location = app.betterweather.places.Places.home(context)))
    val state: StateFlow<MapUiState> = _state.asStateFlow()
    private var player: Job? = null

    private var started = false

    /** What is on screen, after each pan or zoom. */
    private var view: GeoBox? = null
    /** The areas the current data was fetched for. */
    private var gridArea: GeoBox? = null
    private var radarArea: GeoBox? = null
    private var areaJob: Job? = null

    /** Loads when the Map tab is first shown, not at app start. */
    fun start() { if (!started) { started = true; load() } }

    init {
        viewModelScope.launch {
            app.betterweather.places.Places.changes.collect {
                val home = app.betterweather.places.Places.home(context)
                if (home != _state.value.location) { view = null; _state.update { s -> s.copy(location = home) }; if (started) load() }
            }
        }
    }

    /** From Places: the map for another place. */
    fun showPlace(location: Location) {
        if (location.cacheKey == _state.value.location.cacheKey) return
        // The screen is still on the old place; start from the area around the new one.
        view = null
        _state.update { it.copy(location = location, radar = null, grid = null) }
        if (started) load()
    }

    /** Back to your place, as when the Map tab is opened from the tab bar. */
    fun showHome() = showPlace(app.betterweather.places.Places.home(context))

    fun onViewport(box: GeoBox) {
        view = box
        if (!started) return
        areaJob?.cancel()
        // Wait for the finger to rest, so a fling doesn't start a download per frame.
        areaJob = viewModelScope.launch { delay(500); refresh(box, force = false) }
    }

    fun load() {
        areaJob?.cancel()
        val loc = _state.value.location
        val box = view ?: GeoBox.around(loc.latitude, loc.longitude, ForecastGridClient.HALF_LAT, ForecastGridClient.HALF_LON)
        areaJob = viewModelScope.launch { refresh(box, force = true) }
    }

    /**
     * Fetches the forecast grid and the radar again when [box] reaches past what they cover, or is
     * so much smaller that they would look coarse. A margin around the screen means small pans need nothing.
     */
    private suspend fun refresh(box: GeoBox, force: Boolean) = coroutineScope {
        val needGrid = force || _state.value.grid == null || MapAreas.stale(gridArea, box)
        val onRadar = RadarClient.AREA.clip(box)
        val needRadar = onRadar != null && (force || _state.value.radar == null || MapAreas.stale(radarArea, onRadar))
        if (!needGrid && !needRadar) {
            // A refresh this one replaced may have left the spinner on.
            _state.update { it.copy(loading = false) }
            return@coroutineScope
        }
        val area = box.grown(MapAreas.MARGIN)
        _state.update { it.copy(loading = true, error = null) }
        val radar = if (needRadar) async { runCatching { radarClient.fetch(area) }.getOrNull() } else null
        val grid = if (needGrid) async { runCatching { gridClient.fetch(area) }.getOrNull() } else null
        val newRadar = radar?.await()
        val newGrid = grid?.await()
        if (newRadar != null) radarArea = newRadar.quad.box
        if (newGrid != null) gridArea = newGrid.box
        val now = System.currentTimeMillis() / 1000
        _state.update {
            val shownTime = if (force) now else it.step?.time ?: now
            // A failed refresh keeps what is already there; only an empty map is an error.
            val next = it.copy(
                radar = if (needRadar) newRadar ?: it.radar.takeIf { !force } else it.radar,
                grid = newGrid ?: it.grid.takeIf { !force },
                now = now, loading = false,
            )
            next.copy(
                index = MapSteps.nearest(next.steps, shownTime),
                error = if (next.radar == null && next.grid == null) t("Map data could not be loaded. Check the connection and try again.") else null,
            )
        }
    }

    fun setLayer(layer: MapLayer) = _state.update { s ->
        val time = s.step?.time ?: s.now
        val next = s.copy(layer = layer)
        next.copy(index = MapSteps.nearest(next.steps, time))
    }

    fun seek(index: Int) {
        stop()
        _state.update { it.copy(index = index.coerceIn(0, (it.steps.size - 1).coerceAtLeast(0))) }
    }

    /** Plays forward from the current step; from the end it starts over. */
    fun togglePlay() {
        if (player != null) { stop(); return }
        _state.update { s -> s.copy(playing = true, index = if (s.index >= s.steps.size - 1) 0 else s.index) }
        player = viewModelScope.launch {
            while (true) {
                delay(if (_state.value.step?.isRadar == true) 350 else 600)
                val s = _state.value
                if (s.index >= s.steps.size - 1) break
                _state.update { it.copy(index = it.index + 1) }
            }
            stop()
        }
    }

    private fun stop() {
        player?.cancel()
        player = null
        _state.update { it.copy(playing = false) }
    }
}
