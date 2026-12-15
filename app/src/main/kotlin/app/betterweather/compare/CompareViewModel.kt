package app.betterweather.compare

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
import javax.inject.Inject

enum class Span { HOURS_48, DAYS_10 }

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
    /** The day whose source table is open, or null. */
    val openDay: LocalDate? = null,
) {
    val data: CompareData? get() = if (span == Span.HOURS_48) hourly else daily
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

    init {
        load(force = false)
        // Follow a new "your place" set on the Places screen.
        viewModelScope.launch {
            app.betterweather.places.Places.changes.collect {
                val home = app.betterweather.places.Places.home(context)
                if (home != _state.value.location) { _state.update { s -> s.copy(location = home) }; load(force = false) }
            }
        }
    }

    fun refresh() = load(force = true)

    fun setSpan(span: Span) = _state.update { it.copy(span = span) }

    /** Tapping the selected source again clears the selection. */
    fun select(sourceId: String?) = _state.update { it.copy(selected = if (it.selected == sourceId) null else sourceId) }

    /** Opens the source table for the local day that contains [time] (epoch seconds). */
    fun openDayAt(time: Long) = _state.update { s ->
        val date = Instant.ofEpochSecond(time).atZone(s.zone).toLocalDate()
        s.copy(openDay = date.takeIf { d -> s.days.any { it.date == d } } ?: s.days.firstOrNull()?.date)
    }

    fun openDay(date: LocalDate?) = _state.update { it.copy(openDay = date) }

    private fun load(force: Boolean) {
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val s = _state.value
            val bundle = repository.load(s.location, forceRefresh = force)
            val forecasts = bundle.forecasts
            // Widgets read the same cache, so they show what the app just loaded.
            if (forecasts.isNotEmpty()) launch { widgets.update() }
            val now = System.currentTimeMillis() / 1000
            val today = LocalDate.now(s.zone)
            val days = consensus.daily(forecasts, s.zone).filter { !it.date.isBefore(today) }.take(10)
            val flags = consensus.disagreements(days, today)
            _state.update {
                it.copy(
                    loading = false,
                    hourly = forecasts.takeIf { f -> f.isNotEmpty() }?.let { f -> CompareBuilder.hourly(f, now) },
                    daily = forecasts.takeIf { f -> f.isNotEmpty() }?.let { f -> CompareBuilder.daily(f, it.zone, LocalDate.now(it.zone)) },
                    updatedAt = bundle.results.mapNotNull { r ->
                        (r as? app.betterweather.core.data.ProviderResult.Success)?.fetchedAt
                    }.maxOrNull() ?: it.updatedAt,
                    sourceCount = forecasts.size,
                    days = days,
                    flags = flags,
                    failedSources = bundle.failures.map { f -> f.providerId },
                    error = if (forecasts.isEmpty()) bundle.failures.firstOrNull()?.message ?: "No forecast available" else null,
                )
            }
        }
    }

    companion object {
        val DEFAULT_LOCATION = Location("Munich", 48.1372, 11.5761, "DE")
    }
}
