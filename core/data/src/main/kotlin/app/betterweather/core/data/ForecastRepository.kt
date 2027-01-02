package app.betterweather.core.data

import app.betterweather.core.data.accuracy.AccuracyService
import app.betterweather.core.data.cache.CachedForecast
import app.betterweather.core.data.cache.ForecastCache
import app.betterweather.core.data.providers.WeatherProvider
import app.betterweather.core.model.Location
import app.betterweather.core.model.SourceForecast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/** The outcome of loading one provider. */
sealed interface ProviderResult {
    val providerId: String

    /** Data that is fresh enough to show without a warning. */
    data class Success(
        override val providerId: String,
        val forecasts: List<SourceForecast>,
        val fetchedAt: Long,
        val fromCache: Boolean,
    ) : ProviderResult

    /** The fetch failed. [stale] holds older cached data, if any, so the app can still show it. */
    data class Failure(
        override val providerId: String,
        val message: String,
        val stale: CachedForecast?,
    ) : ProviderResult
}

/** Everything known about one place: one result per provider that covers it. */
data class ForecastBundle(
    val location: Location,
    val results: List<ProviderResult>,
) {
    /** All forecasts that can be shown, including stale ones from failed providers. */
    val forecasts: List<SourceForecast>
        get() = results.flatMap {
            when (it) {
                is ProviderResult.Success -> it.forecasts
                is ProviderResult.Failure -> it.stale?.forecasts.orEmpty()
            }
        }

    val failures: List<ProviderResult.Failure>
        get() = results.filterIsInstance<ProviderResult.Failure>()
}

/**
 * Loads forecasts from every provider in parallel. Fresh cache entries are used without a
 * network request; each provider fails on its own without affecting the others.
 */
class ForecastRepository(
    private val providers: List<WeatherProvider>,
    private val cache: ForecastCache,
    private val maxAgeSeconds: Long = DEFAULT_MAX_AGE_SECONDS,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
    /** Measures each source against a nearby station and weights the sources by it; null keeps the fixed rule. */
    private val accuracy: AccuracyService? = null,
    /** How long a load waits for that measuring (two more requests) before it goes on with the weights it has. */
    private val scoringWaitMillis: Long = 4_000,
) {
    /** Measuring goes on here when a load does not wait for it. */
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** One download per source and place at a time: Today, Compare and the widgets often ask for the same one at once. */
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun load(
        location: Location,
        forceRefresh: Boolean = false,
        enabledProviderIds: Set<String>? = null,
    ): ForecastBundle = coroutineScope {
        val active = providers.filter {
            it.covers(location) && (enabledProviderIds == null || it.id in enabledProviderIds)
        }
        // Runs beside the forecasts, at most every few hours per place, and never fails the load.
        val scoring = accuracy?.let { a -> background.async { a.refreshIfDue(location) } }
        val results = active.map { provider ->
            async { loadOne(provider, location, forceRefresh) }
        }.awaitAll()
        if (accuracy == null) return@coroutineScope ForecastBundle(location, results)
        accuracy.record(location, results.filterIsInstance<ProviderResult.Success>().filter { !it.fromCache }.flatMap { it.forecasts })
        // Real time, also under a test's virtual clock.
        if (scoring != null) withContext(Dispatchers.Default) { withTimeoutOrNull(scoringWaitMillis) { scoring.await() } }
        val weights = accuracy.weights(location)
        ForecastBundle(location, results.map { r ->
            when (r) {
                is ProviderResult.Success -> r.copy(forecasts = AccuracyService.weigh(r.forecasts, weights))
                is ProviderResult.Failure -> r.copy(stale = r.stale?.let { it.copy(forecasts = AccuracyService.weigh(it.forecasts, weights)) })
            }
        })
    }

    /**
     * What is already on the phone for [location], however old, without any network request. For showing something
     * at once while [load] is still waiting for an answer.
     */
    suspend fun cached(location: Location): ForecastBundle {
        val weights = accuracy?.weights(location).orEmpty()
        return ForecastBundle(location, providers.filter { it.covers(location) }.mapNotNull { p ->
            runCatching { cache.get(p.id, location.cacheKey) }.getOrNull()
                ?.let { ProviderResult.Success(p.id, AccuracyService.weigh(it.forecasts, weights), it.fetchedAt, fromCache = true) }
        })
    }

    private suspend fun loadOne(provider: WeatherProvider, location: Location, forceRefresh: Boolean): ProviderResult {
        val lock = locks.getOrPut("${provider.id}|${location.cacheKey}") { Mutex() }
        if (lock.tryLock()) {
            try { return loadLocked(provider, location, forceRefresh, asked = null) } finally { lock.unlock() }
        }
        // Someone else is fetching this right now: what they bring is new enough, even for a forced refresh.
        val asked = clock()
        return lock.withLock { loadLocked(provider, location, forceRefresh, asked) }
    }

    private suspend fun loadLocked(provider: WeatherProvider, location: Location, forceRefresh: Boolean, asked: Long?): ProviderResult {
        val key = location.cacheKey
        val cached = runCatching { cache.get(provider.id, key) }.getOrNull()
        val now = clock()
        // "in": an entry from the future (the phone's clock was set back) is not fresh.
        val fresh = cached != null && now - cached.fetchedAt in 0 until maxAgeSeconds
        val justFetched = asked != null && cached != null && cached.fetchedAt in (asked - IN_FLIGHT_SECONDS)..now
        if (cached != null && ((!forceRefresh && fresh) || justFetched)) {
            return ProviderResult.Success(provider.id, cached.forecasts, cached.fetchedAt, fromCache = true)
        }
        return try {
            val forecasts = provider.fetch(location.rounded())
            val entry = CachedForecast(provider.id, key, now, forecasts)
            runCatching { cache.put(entry) }
            ProviderResult.Success(provider.id, forecasts, now, fromCache = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProviderResult.Failure(provider.id, e.message ?: e::class.simpleName.orEmpty(), cached)
        }
    }

    /**
     * Drops cached forecasts older than [keepSeconds]. Without this every place ever looked at stays in the database,
     * and "where I am" adds a new place each time you move about a kilometre.
     */
    suspend fun prune(keepSeconds: Long = KEEP_SECONDS) {
        runCatching { cache.deleteOlderThan(clock() - keepSeconds) }
    }

    companion object {
        /** No request runs longer than this, so an entry this young was being fetched while the caller waited. */
        private const val IN_FLIGHT_SECONDS = 20L
        const val DEFAULT_MAX_AGE_SECONDS = 30L * 60
        /** Older than this, a forecast is no use even as a stand-in when offline. */
        const val KEEP_SECONDS = 3L * 24 * 3600
    }
}
