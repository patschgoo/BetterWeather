package app.betterweather.compare

import app.betterweather.settings.t

import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.betterweather.core.consensus.Consensus
import app.betterweather.core.consensus.ConsensusDay
import app.betterweather.core.consensus.Disagreement
import app.betterweather.core.data.ForecastRepository
import app.betterweather.core.model.Location
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import app.betterweather.core.model.placeZone
import javax.inject.Inject

/** What Compare shows: the next 48 hours, 10 days, or one day hour by hour (opened from Places). */
enum class Span { HOURS_48, DAYS_10, DAY }

data class CompareUiState(
    val location: Location,
    val loading: Boolean = true,
    val hourly: CompareData? = null,
    val daily: CompareData? = null,
    val updatedAt: Long? = null,
    val sourceCount: Int = 0,
    val failedSources: List<String> = emptyList(),
    /** Set when nothing at all could be loaded. */
    val error: String? = null,
    val span: Span = Span.HOURS_48,
    /** The source brought forward in every chart, or null for none. */
    val selected: String? = null,
    val zone: ZoneId = ZoneId.systemDefault(),
    /** Each local day's consensus and per-source summary, for the day sheet. */
    val days: List<ConsensusDay> = emptyList(),
    /** Where the sources clearly disagree, earliest first. */
    val flags: List<Disagreement> = emptyList(),
    /** Days where only one or two sources are far off, for the quiet line under the banner. */
    val farOff: List<app.betterweather.core.consensus.FarOffDay> = emptyList(),
    /** The day whose source table is open, or null. */
    val openDay: LocalDate? = null,
    /** The day picked in Places, shown hour by hour, and its charts. */
    val day: LocalDate? = null,
    val dayData: CompareData? = null,
    /** True when a day was opened from Today or Places: a back arrow returns there. */
    val fromPlaces: Boolean = false,
    /** What changed since yesterday at this place, for the card on a day. */
    val changes: app.betterweather.changes.ChangeView? = null,
) {
    val data: CompareData? get() = when (span) {
        Span.HOURS_48 -> hourly
        Span.DAYS_10 -> daily
        Span.DAY -> dayData
    }

    /** At [place]; what was loaded for another place goes, so it never shows under the new name. */
    fun at(place: Location): CompareUiState = if (place.cacheKey == location.cacheKey) copy(location = place)
        else copy(location = place, hourly = null, daily = null, dayData = null, updatedAt = null, sourceCount = 0, failedSources = emptyList(),
            error = null, days = emptyList(), flags = emptyList(), farOff = emptyList(), openDay = null, changes = null)
}

@HiltViewModel
class CompareViewModel @Inject constructor(
    private val repository: ForecastRepository,
    private val widgets: app.betterweather.widget.WidgetUpdater,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
) : ViewModel() {

    // Declared before init: load() may run synchronously on the main dispatcher.
    private val consensus = Consensus()

    // Compare shows your place (the first in your Places list).
    private val _state = MutableStateFlow(CompareUiState(location = app.betterweather.places.Places.home(context)))
    val state: StateFlow<CompareUiState> = _state.asStateFlow()

    /** When the last load started (epoch ms). Before init, which sets it. */
    private var loadedAt = 0L

    init {
        load(force = false)
        // Follow a new "your place" set on the Places screen.
        viewModelScope.launch {
            app.betterweather.places.Places.changes.collect {
                val home = app.betterweather.places.Places.home(context)
                if (!_state.value.fromPlaces && home != _state.value.location) { _state.update { s -> s.at(home) }; load(force = false) }
            }
        }
        // Switching a source on or off in Settings reloads with the new set.
        viewModelScope.launch {
            app.betterweather.settings.AppSettings.state.map { it.sourcesOff }.distinctUntilChanged().drop(1).collect { load(force = false) }
        }
        viewModelScope.launch { app.betterweather.AppResumed.stale { loadedAt }.collect { load(force = false) } }
    }

    fun refresh() = load(force = true)

    fun setSpan(span: Span) = _state.update { it.copy(span = if (span == Span.DAY && it.day == null) Span.HOURS_48 else span) }

    /** From Places: a place's day, hour by hour. */
    fun showDay(location: Location, date: LocalDate) {
        _state.update {
            it.at(location).copy(day = date, span = Span.DAY, fromPlaces = true, openDay = null, selected = null,
                dayData = if (date == it.day) it.at(location).dayData else null)
        }
        load(force = false)
    }

    /** Back to your place, as when Compare is opened from the tab bar. */
    fun showHome() {
        val home = app.betterweather.places.Places.home(context)
        val s = _state.value
        if (!s.fromPlaces && s.location.cacheKey == home.cacheKey) return
        _state.update { it.at(home).copy(day = null, dayData = null, span = if (it.span == Span.DAY) Span.HOURS_48 else it.span, fromPlaces = false, openDay = null) }
        load(force = false)
    }

    /** Tapping the selected source again clears the selection. */
    fun select(sourceId: String?) = _state.update { it.copy(selected = if (it.selected == sourceId) null else sourceId) }

    /** Opens the source table for the local day that contains [time] (epoch seconds). */
    fun openDayAt(time: Long) = _state.update { s ->
        val date = Instant.ofEpochSecond(time).atZone(s.zone).toLocalDate()
        s.copy(openDay = date.takeIf { d -> s.days.any { it.date == d } } ?: s.days.firstOrNull()?.date)
    }

    fun openDay(date: LocalDate?) = _state.update { it.copy(openDay = date) }

    private fun load(force: Boolean) {
        loadedAt = System.currentTimeMillis()
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val s = _state.value
            val bundle = repository.load(s.location, forceRefresh = force)
            // A newer request for another place wins.
            if (_state.value.location.cacheKey != s.location.cacheKey) return@launch
            val forecasts = app.betterweather.settings.AppSettings.keep(bundle.forecasts)
            // Widgets read the same cache, so they show what the app just loaded.
            if (forecasts.isNotEmpty() && !s.fromPlaces) launch { widgets.update() }
            val now = System.currentTimeMillis() / 1000
            val zone = bundle.forecasts.placeZone()
            val today = LocalDate.now(zone)
            val days = consensus.daily(forecasts, zone).filter { !it.date.isBefore(today) }.take(10)
            val flags = consensus.disagreements(days, today)
            val changes = if (forecasts.isEmpty()) null else runCatching { app.betterweather.changes.ChangeStore.record(context, s.location, forecasts, zone) }.getOrNull()
            _state.update {
                it.copy(
                    loading = false,
                    zone = zone,
                    hourly = forecasts.takeIf { f -> f.isNotEmpty() }?.let { f -> CompareBuilder.hourly(f, now) },
                    daily = forecasts.takeIf { f -> f.isNotEmpty() }?.let { f -> CompareBuilder.daily(f, zone, today) },
                    dayData = it.day?.let { d -> forecasts.takeIf { f -> f.isNotEmpty() }?.let { f -> CompareBuilder.day(f, zone, d) } },
                    updatedAt = bundle.results.mapNotNull { r ->
                        (r as? app.betterweather.core.data.ProviderResult.Success)?.fetchedAt
                    }.maxOrNull() ?: it.updatedAt,
                    sourceCount = forecasts.size,
                    days = days,
                    flags = flags,
                    farOff = consensus.farOff(days, today),
                    changes = changes,
                    failedSources = bundle.failures.map { f -> f.providerId },
                    error = if (forecasts.isEmpty()) bundle.failures.firstOrNull()?.message ?: t("No forecast available") else null,
                )
            }
        }
    }

    companion object {
        val DEFAULT_LOCATION = Location("Munich", 48.1372, 11.5761, "DE")
    }
}
