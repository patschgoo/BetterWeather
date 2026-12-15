package app.betterweather.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.betterweather.core.data.maps.ForecastGridClient
import app.betterweather.core.data.maps.RadarClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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

    /** Loads when the Map tab is first shown, not at app start. */
    fun start() { if (!started) { started = true; load() } }

    init {
        viewModelScope.launch {
            app.betterweather.places.Places.changes.collect {
                val home = app.betterweather.places.Places.home(context)
                if (home != _state.value.location) { _state.update { s -> s.copy(location = home) }; if (started) load() }
            }
        }
    }

    /** From Places: the map for another place. */
    fun showPlace(location: Location) {
        if (location.cacheKey == _state.value.location.cacheKey) return
        _state.update { it.copy(location = location, radar = null, grid = null) }
        if (started) load()
    }

    /** Back to your place, as when the Map tab is opened from the tab bar. */
    fun showHome() = showPlace(app.betterweather.places.Places.home(context))

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val loc = _state.value.location
            val radar = async { runCatching { radarClient.fetch(loc.latitude, loc.longitude) }.getOrNull() }
            val grid = async { runCatching { gridClient.fetch(loc.latitude, loc.longitude) }.getOrNull() }
            val r = radar.await()
            val g = grid.await()
            val now = System.currentTimeMillis() / 1000
            _state.update {
                val next = it.copy(radar = r, grid = g, now = now, loading = false,
                    error = if (r == null && g == null) "Map data could not be loaded. Check the connection and try again." else null)
                next.copy(index = MapSteps.nearest(next.steps, now))
            }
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
