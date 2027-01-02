package app.betterweather.core.data.accuracy

import app.betterweather.core.consensus.AccuracyScorer
import app.betterweather.core.data.providers.OpenMeteoProvider
import app.betterweather.core.model.AccuracyRules
import app.betterweather.core.model.Location
import app.betterweather.core.model.PlaceAccuracy
import app.betterweather.core.model.SourceForecast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Measures how accurate each source is at a place and turns that into weights for the median.
 *
 * Every [REFRESH_SECONDS] per place (about 10 km, see [AccuracyRules.placeKey]) it fetches the nearest station's
 * measurements of the last [AccuracyRules.DAYS] days and what the sources forecast a day ahead for those hours:
 * Open-Meteo's models from its Previous Runs API, the others (MET Norway, DWD) from this app's own log, which
 * [record] fills on every fresh fetch. No station within [AccuracyRules.MAX_STATION_KM]: no weights, the fixed rule
 * stays.
 */
class AccuracyService(
    private val store: AccuracyStore,
    private val observations: ObservationClient,
    private val pastForecasts: PastForecastClient,
    private val models: List<OpenMeteoProvider.Model> = OpenMeteoProvider.DEFAULT_MODELS + OpenMeteoProvider.REGIONAL_MODELS,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    /** The scores for [location], if any were worked out. */
    suspend fun accuracy(location: Location): PlaceAccuracy? = runCatching { store.get(AccuracyRules.placeKey(location)) }.getOrNull()

    /** How much each source counts at [location]; empty for the fixed rule. */
    suspend fun weights(location: Location): Map<String, Double> = accuracy(location)?.weights().orEmpty()

    /**
     * Keeps the day-ahead part (hours [LOG_FROM_HOURS] to [LOG_UNTIL_HOURS] after the fetch) of the sources that
     * have no Previous Runs history, so they can be judged once those hours have passed.
     */
    suspend fun record(location: Location, forecasts: List<SourceForecast>) {
        val key = AccuracyRules.placeKey(location)
        runCatching {
            for (f in forecasts) {
                if (f.providerId == OpenMeteoProvider.ID) continue
                val from = f.fetchedAt + LOG_FROM_HOURS * 3600
                val until = f.fetchedAt + LOG_UNTIL_HOURS * 3600
                val day = f.hourly.filter { it.time in from until until }
                    .map { it.copy(precipitationProbabilityPct = null, windGustMs = null, windDirectionDeg = null, cloudCoverPct = null, condition = null) }
                if (day.isNotEmpty()) store.log(key, f.sourceId, day)
            }
        }
    }

    /**
     * Works the scores out again when the last ones are older than [REFRESH_SECONDS]; after a failed or interrupted
     * try, again after [RETRY_SECONDS]. Never throws.
     */
    suspend fun refreshIfDue(location: Location): PlaceAccuracy? {
        val key = AccuracyRules.placeKey(location)
        val now = clock()
        val last = runCatching { store.lastAttempt(key) }.getOrNull()
        if (last != null && now - last < REFRESH_SECONDS) return null
        return try {
            // Until it has worked, this counts as an old try that is due again soon.
            store.setLastAttempt(key, now - REFRESH_SECONDS + RETRY_SECONDS)
            refresh(location, key, now).also { store.setLastAttempt(key, now) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun refresh(location: Location, key: String, now: Long): PlaceAccuracy = coroutineScope {
        val since = now - AccuracyRules.DAYS * 86_400L
        val here = models.filter { !it.onlyHome || it.home?.contains(location) == true }
        // Only the centre of the ~10 km square goes out, not the place itself.
        val centre = AccuracyRules.centre(location)
        val station = async { observations.fetch(centre, now) }
        val past = async { pastForecasts.fetch(centre.latitude, centre.longitude, here) }
        val record = station.await()
        val result = if (record == null) {
            past.cancel()
            PlaceAccuracy(key, now)
        } else {
            // When Open-Meteo fails (its rate limit) this throws and the older scores stay.
            val all = past.await() + store.logged(key, since)
            val obs = record.hours.filter { it.time in since..now }
            PlaceAccuracy(key, now, record.station, AccuracyScorer.score(obs, all))
        }
        store.put(result)
        store.prune(now - KEEP_SECONDS)
        result
    }

    companion object {
        const val REFRESH_SECONDS = 6L * 3600
        const val RETRY_SECONDS = 30L * 60
        const val LOG_FROM_HOURS = 18L
        const val LOG_UNTIL_HOURS = 42L
        const val KEEP_SECONDS = (AccuracyRules.DAYS + 3) * 86_400L

        /** [forecasts] with each source's measured weight at this place, when there are any. */
        fun weigh(forecasts: List<SourceForecast>, weights: Map<String, Double>): List<SourceForecast> =
            if (weights.isEmpty()) forecasts
            else forecasts.map { it.copy(skillWeight = weights[it.sourceId] ?: AccuracyRules.UNKNOWN_WEIGHT) }
    }
}
