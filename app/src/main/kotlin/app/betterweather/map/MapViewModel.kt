package app.betterweather.map

import app.betterweather.settings.t

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.betterweather.core.data.maps.ForecastGrid
import app.betterweather.core.data.maps.ForecastGridClient
import app.betterweather.core.data.maps.GeoBox
import app.betterweather.core.data.maps.RadarClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.betterweather.core.model.Location
import app.betterweather.core.model.placeZone
import javax.inject.Inject

@HiltViewModel
class MapViewModel @Inject constructor(
    private val radarClient: RadarClient,
    private val gridClient: ForecastGridClient,
    private val repository: app.betterweather.core.data.ForecastRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
) : ViewModel() {

    private val _state = MutableStateFlow(MapUiState(location = app.betterweather.places.Places.home(context)))
    val state: StateFlow<MapUiState> = _state.asStateFlow()
    private var player: Job? = null

    private var started = false

    /** What is on screen, after each pan or zoom. */
    private var view: GeoBox? = null
    /** The last good forecast grid of each layer, with the area it covers. Layers ask for different data. */
    private val grids = mutableMapOf<MapLayer, ForecastGrid>()
    private var radarArea: GeoBox? = null
    /** Downloads under way, with the area they will cover, so a small pan doesn't cancel and restart them. */
    private var gridJob: Job? = null
    private var gridJobArea: GeoBox? = null
    private var gridJobLayer: MapLayer? = null
    private var radarJob: Job? = null
    private var radarJobArea: GeoBox? = null
    private var viewJob: Job? = null
    /** The last forecast download failed (often Open-Meteo's per-minute limit); what is shown may not reach the edges. */
    private var gridFailed = false

    /** Loads when the Map tab is first shown, not at app start. */
    fun start() { if (!started || System.currentTimeMillis() - loadedAt > STALE_MS) { started = true; load() } }

    private var loadedAt = 0L

    init {
        viewModelScope.launch {
            app.betterweather.places.Places.changes.collect {
                val home = app.betterweather.places.Places.home(context)
                if (home != _state.value.location) { view = null; _state.update { s -> s.copy(location = home) }; if (started) load() }
            }
        }
    }

    init {
        // Back after a while: the radar and "now" are old by then.
        viewModelScope.launch { app.betterweather.AppResumed.stale(STALE_MS) { loadedAt }.collect { if (started) load() } }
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
        viewJob?.cancel()
        // Wait for the finger to rest, so a fling doesn't start a download per frame.
        viewJob = viewModelScope.launch { delay(600); ensure(box, force = false) }
    }

    /** First load, a new place, or Retry: start over around the place or the current screen. */
    fun load() {
        loadedAt = System.currentTimeMillis()
        val loc = _state.value.location
        val box = view ?: GeoBox.around(loc.latitude, loc.longitude, ForecastGridClient.HALF_LAT, ForecastGridClient.HALF_LON)
        ensure(box, force = true)
        findZone(loc)
    }

    private var zoneJob: Job? = null

    /** The place's time zone comes with its forecast: the saved one, or a new one for a place not seen yet. */
    private fun findZone(loc: Location) {
        zoneJob?.cancel()
        zoneJob = viewModelScope.launch {
            val phone = java.time.ZoneId.systemDefault()
            var all = runCatching { repository.cached(loc).forecasts }.getOrDefault(emptyList())
            if (all.none { it.timeZone != null }) all = repository.load(loc).forecasts
            _state.update { if (it.location.cacheKey == loc.cacheKey) it.copy(zone = all.placeZone(phone), phoneZone = phone) else it }
        }
    }

    /**
     * Fetches the current layer's forecast grid, and for rain the radar, when [box] reaches past what they
     * cover or is so much smaller that they would look coarse. A margin around the screen means small pans
     * need nothing, and a download already under way for a bigger area is left to finish.
     */
    private fun ensure(box: GeoBox, force: Boolean) {
        val layer = _state.value.layer
        if (force) { grids.clear(); radarArea = null }
        val area = box.grown(MapAreas.MARGIN)

        val running = gridJob?.isActive == true && gridJobLayer == layer && !force && !MapAreas.stale(gridJobArea, box)
        if (MapAreas.stale(grids[layer]?.box, box) && !running) {
            gridJob?.cancel()
            gridJobArea = area; gridJobLayer = layer
            gridJob = viewModelScope.launch {
                val g = runCatching { gridClient.fetch(area, variables = layer.variables) }.getOrNull()
                gridFailed = g == null
                if (g != null) grids[layer] = g
            }.apply {
                // Runs once the job is no longer active, so the spinner can go off.
                invokeOnCompletion { publish() }
            }
        }

        val onRadar = RadarClient.AREA.clip(box)
        val radarRunning = radarJob?.isActive == true && !force && onRadar != null && !MapAreas.stale(radarJobArea, onRadar)
        if (layer == MapLayer.RAIN && onRadar != null && MapAreas.stale(radarArea, onRadar) && !radarRunning) {
            radarJob?.cancel()
            radarJobArea = RadarClient.AREA.clip(area)
            radarJob = viewModelScope.launch {
                val r = runCatching { radarClient.fetch(area) }.getOrNull()
                if (r != null) { radarArea = r.quad.box; _state.update { it.copy(radar = r) } }
                else if (force) _state.update { it.copy(radar = null) }
            }.apply { invokeOnCompletion { publish() } }
        }
        publish(startedNow = force)
    }

    /** Shows the newest data for the current layer, staying at the time on screen. */
    private fun publish(startedNow: Boolean = false) {
        val now = System.currentTimeMillis() / 1000
        val busy = gridJob?.isActive == true || radarJob?.isActive == true
        _state.update {
            val shownTime = if (startedNow) now else it.step?.time ?: now
            val next = it.copy(grid = grids[it.layer], now = now, loading = busy)
            next.copy(
                index = MapSteps.nearest(next.steps, shownTime),
                // A failed download keeps what is there, but says so: the picture may not reach the edges.
                error = if (gridFailed || (!busy && next.radar == null && next.grid == null))
                    t("Map data could not be loaded. Check the connection and try again.") else null,
            )
        }
    }

    fun setLayer(layer: MapLayer) {
        _state.update { s ->
            val time = s.step?.time ?: s.now
            val next = s.copy(layer = layer, grid = grids[layer])
            next.copy(index = MapSteps.nearest(next.steps, time))
        }
        if (started) {
            val loc = _state.value.location
            ensure(view ?: GeoBox.around(loc.latitude, loc.longitude, ForecastGridClient.HALF_LAT, ForecastGridClient.HALF_LON), force = false)
        }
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

    private companion object {
        const val STALE_MS = 15 * 60_000L
    }
}
