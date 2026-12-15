package app.betterweather.compare

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.betterweather.core.data.ForecastRepository
import app.betterweather.core.model.Location
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
) {
    val data: CompareData? get() = if (span == Span.HOURS_48) hourly else daily
}

@HiltViewModel
class CompareViewModel @Inject constructor(
    private val repository: ForecastRepository,
) : ViewModel() {

    // Until search and favourites exist (a later step), the app shows Munich.
    private val _state = MutableStateFlow(CompareUiState(location = DEFAULT_LOCATION))
    val state: StateFlow<CompareUiState> = _state.asStateFlow()

    init { load(force = false) }

    fun refresh() = load(force = true)

    fun setSpan(span: Span) = _state.update { it.copy(span = span) }

    /** Tapping the selected source again clears the selection. */
    fun select(sourceId: String?) = _state.update { it.copy(selected = if (it.selected == sourceId) null else sourceId) }

    private fun load(force: Boolean) {
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val s = _state.value
            val bundle = repository.load(s.location, forceRefresh = force)
            val forecasts = bundle.forecasts
            val now = System.currentTimeMillis() / 1000
            _state.update {
                it.copy(
                    loading = false,
                    hourly = forecasts.takeIf { f -> f.isNotEmpty() }?.let { f -> CompareBuilder.hourly(f, now) },
                    daily = forecasts.takeIf { f -> f.isNotEmpty() }?.let { f -> CompareBuilder.daily(f, it.zone, LocalDate.now(it.zone)) },
                    updatedAt = bundle.results.mapNotNull { r ->
                        (r as? app.betterweather.core.data.ProviderResult.Success)?.fetchedAt
                    }.maxOrNull() ?: it.updatedAt,
                    sourceCount = forecasts.size,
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
