package app.betterweather.places

import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.betterweather.core.data.ForecastRepository
import app.betterweather.core.data.places.PlaceResult
import app.betterweather.core.data.places.PlaceSearch
import app.betterweather.core.model.Location
import app.betterweather.widget.WidgetForecast
import app.betterweather.widget.WidgetForecastBuilder
import app.betterweather.widget.WidgetUpdater
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.betterweather.core.model.placeZone
import javax.inject.Inject

/** A place in the list with its weather now (null until loaded or when every source failed). */
data class PlaceRow(val location: Location, val forecast: WidgetForecast? = null)

data class PlacesUiState(
    val favourites: List<PlaceRow> = emptyList(),
    /** Where you are, when location is allowed and a fix exists. */
    val here: PlaceRow? = null,
    val locationAllowed: Boolean = false,
    /** The person said "Not now" to the location card. */
    val askedForLocation: Boolean = false,
    val query: String = "",
    val results: List<PlaceResult> = emptyList(),
    val searching: Boolean = false,
    val editing: Boolean = false,
) {
    fun saved(l: Location) = favourites.any { it.location.cacheKey == l.cacheKey }
}

@HiltViewModel
class PlacesViewModel @Inject constructor(
    private val repository: ForecastRepository,
    private val search: PlaceSearch,
    private val widgets: WidgetUpdater,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(PlacesUiState())
    val state: StateFlow<PlacesUiState> = _state.asStateFlow()
    private var searchJob: Job? = null

    /** When the last load started (epoch ms). Before init, which sets it. */
    private var loadedAt = 0L

    init {
        reload()
        viewModelScope.launch {
            app.betterweather.settings.AppSettings.state.map { it.sourcesOff }.distinctUntilChanged().drop(1).collect { reload() }
        }
        viewModelScope.launch { app.betterweather.AppResumed.stale { loadedAt }.collect { reload() } }
    }

    /** Reads the stored places and loads their weather (from the shared cache when fresh). */
    fun reload() {
        loadedAt = System.currentTimeMillis()
        val favourites = Places.favourites(context)
        val allowed = Locator.allowed(context)
        val here = if (allowed) Places.here(context)?.location else null
        val old = (_state.value.favourites + listOfNotNull(_state.value.here)).associateBy { it.location.cacheKey }
        _state.update {
            it.copy(
                favourites = favourites.map { l -> old[l.cacheKey]?.copy(location = l) ?: PlaceRow(l) },
                here = here?.let { l -> old[l.cacheKey] ?: PlaceRow(l) },
                locationAllowed = allowed,
                askedForLocation = Places.askedForLocation(context),
            )
        }
        viewModelScope.launch {
            val all = listOfNotNull(here) + favourites
            val loaded = all.distinctBy { it.cacheKey }.map { l -> async { l.cacheKey to summary(l) } }.awaitAll().toMap()
            _state.update { s ->
                s.copy(
                    favourites = s.favourites.map { r -> r.copy(forecast = loaded[r.location.cacheKey] ?: r.forecast) },
                    here = s.here?.let { r -> r.copy(forecast = loaded[r.location.cacheKey] ?: r.forecast) },
                )
            }
        }
    }

    private suspend fun summary(l: Location): WidgetForecast? = runCatching {
        val all = repository.load(l).forecasts
        val forecasts = app.betterweather.settings.AppSettings.keep(all)
        if (forecasts.isEmpty()) null
        else WidgetForecastBuilder.build(l.name, forecasts, System.currentTimeMillis() / 1000, all.placeZone(), where = l)
    }.getOrNull()

    /** Results appear as you type, after a short pause. */
    fun setQuery(q: String) {
        _state.update { it.copy(query = q, searching = q.trim().length >= 2, results = if (q.isBlank()) emptyList() else it.results) }
        searchJob?.cancel()
        if (q.trim().length < 2) { _state.update { it.copy(results = emptyList(), searching = false) }; return }
        searchJob = viewModelScope.launch {
            delay(300)
            val results = runCatching { search.search(q) }.getOrDefault(emptyList())
            _state.update { if (it.query == q) it.copy(results = results, searching = false) else it }
        }
    }

    fun add(result: PlaceResult) {
        val list = Places.favourites(context)
        if (list.none { it.cacheKey == result.location.cacheKey }) save(list + result.location)
        setQuery("")
    }

    fun remove(l: Location) {
        val list = Places.favourites(context)
        // Keep at least one place: it is the default for the app and every widget.
        if (list.size > 1) save(list.filterNot { it.cacheKey == l.cacheKey })
    }

    /** Your place is the first in the list. */
    fun makeYourPlace(l: Location) {
        val list = Places.favourites(context)
        save(listOf(l) + list.filterNot { it.cacheKey == l.cacheKey })
    }

    fun move(from: Int, to: Int) {
        val list = Places.favourites(context).toMutableList()
        if (from !in list.indices || to !in list.indices || from == to) return
        list.add(to, list.removeAt(from))
        save(list)
    }

    fun setEditing(on: Boolean) = _state.update { it.copy(editing = on, query = "", results = emptyList()) }

    /** After the permission answer: find where you are and show it. */
    fun locationAnswered(granted: Boolean) {
        if (!granted) { notNow(); return }
        viewModelScope.launch {
            Locator.update(context, force = true)
            reload()
            widgets.update()
        }
    }

    fun notNow() {
        Places.setAskedForLocation(context)
        _state.update { it.copy(askedForLocation = true) }
    }

    private fun save(list: List<Location>) {
        val before = Places.home(context)
        Places.setFavourites(context, list)
        // The radar pictures are of the area around your place.
        if (list.first().cacheKey != before.cacheKey) app.betterweather.widget.WidgetRefresh.reloadRadar(context)
        reload()
        viewModelScope.launch { widgets.update() }
    }
}
