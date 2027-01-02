package app.betterweather.core.data

import app.betterweather.core.data.cache.CachedForecast
import app.betterweather.core.data.cache.ForecastCache
import app.betterweather.core.data.providers.ProviderException
import app.betterweather.core.data.providers.WeatherProvider
import app.betterweather.core.model.HourlyPoint
import app.betterweather.core.model.Location
import app.betterweather.core.model.SourceForecast
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForecastRepositoryTest {
    private val munich = Location("Munich", 48.137154, 11.576124, "DE")
    private val oslo = Location("Oslo", 59.9139, 10.7522, "NO")
    private var now = 1_765_850_000L

    private class InMemoryCache : ForecastCache {
        val entries = mutableMapOf<Pair<String, String>, CachedForecast>()
        override suspend fun get(providerId: String, locationKey: String) = entries[providerId to locationKey]
        override suspend fun put(entry: CachedForecast) { entries[entry.providerId to entry.locationKey] = entry }
        override suspend fun deleteOlderThan(epochSeconds: Long) { entries.values.removeAll { it.fetchedAt < epochSeconds } }
    }

    private class FakeProvider(
        override val id: String,
        var fail: Boolean = false,
        val delayMs: Long = 0,
        val onlyCountry: String? = null,
    ) : WeatherProvider {
        override val label = id
        override val attribution = ""
        var calls = 0
        var lastLocation: Location? = null
        override fun covers(location: Location) = onlyCountry == null || location.countryCode == onlyCountry
        override suspend fun fetch(location: Location): List<SourceForecast> {
            calls++
            lastLocation = location
            delay(delayMs)
            if (fail) throw ProviderException(id, "$id is down")
            return listOf(SourceForecast(id, id, id, 0, listOf(HourlyPoint(time = 0, temperatureC = 1.0))))
        }
    }

    private fun repo(vararg providers: WeatherProvider, cache: ForecastCache = InMemoryCache()) =
        ForecastRepository(providers.toList(), cache, clock = { now })

    @Test fun usesFreshCacheWithoutNetwork() = runTest {
        val p = FakeProvider("a")
        val repo = repo(p)
        repo.load(munich)
        now += 29 * 60
        val second = repo.load(munich)
        assertEquals(1, p.calls)
        assertTrue((second.results.single() as ProviderResult.Success).fromCache)
    }

    @Test fun refetchesAfterThirtyMinutes() = runTest {
        val p = FakeProvider("a")
        val repo = repo(p)
        repo.load(munich)
        now += 30 * 60
        val second = repo.load(munich)
        assertEquals(2, p.calls)
        assertFalse((second.results.single() as ProviderResult.Success).fromCache)
    }

    @Test fun forceRefreshSkipsCache() = runTest {
        val p = FakeProvider("a")
        val repo = repo(p)
        repo.load(munich)
        repo.load(munich, forceRefresh = true)
        assertEquals(2, p.calls)
    }

    @Test fun oneFailingProviderDoesNotBreakOthers() = runTest {
        val bundle = repo(FakeProvider("good"), FakeProvider("bad", fail = true)).load(munich)
        assertEquals(1, bundle.forecasts.size)
        val failure = bundle.failures.single()
        assertEquals("bad", failure.providerId)
        assertEquals("bad is down", failure.message)
        assertNull(failure.stale)
    }

    @Test fun failureFallsBackToStaleCache() = runTest {
        val p = FakeProvider("a")
        val repo = repo(p)
        repo.load(munich)
        now += 3 * 3600
        p.fail = true
        val bundle = repo.load(munich)
        val failure = bundle.failures.single()
        assertNotNull(failure.stale)
        assertEquals(1, bundle.forecasts.size)
    }

    @Test fun cachedGivesOldDataWithoutNetwork() = runTest {
        val p = FakeProvider("a")
        val repo = repo(p, FakeProvider("de", onlyCountry = "DE"))
        assertTrue(repo.cached(oslo).forecasts.isEmpty())
        repo.load(oslo)
        now += 8 * 3600
        assertEquals(1, repo.cached(oslo).forecasts.size)
        assertEquals(1, p.calls)
    }

    @Test fun skipsProvidersThatDoNotCoverTheLocation() = runTest {
        val germanOnly = FakeProvider("de", onlyCountry = "DE")
        val repo = repo(FakeProvider("world"), germanOnly)
        assertEquals(1, repo.load(oslo).results.size)
        assertEquals(0, germanOnly.calls)
        assertEquals(2, repo.load(munich).results.size)
    }

    @Test fun respectsEnabledProviders() = runTest {
        val a = FakeProvider("a")
        val b = FakeProvider("b")
        val bundle = repo(a, b).load(munich, enabledProviderIds = setOf("b"))
        assertEquals(listOf("b"), bundle.results.map { it.providerId })
        assertEquals(0, a.calls)
    }

    @Test fun fetchesInParallel() = runTest {
        val repo = repo(FakeProvider("a", delayMs = 1000), FakeProvider("b", delayMs = 1000), FakeProvider("c", delayMs = 1000))
        repo.load(munich)
        assertEquals(1000L, currentTime)
    }

    @Test fun sendsRoundedCoordinates() = runTest {
        val p = FakeProvider("a")
        repo(p).load(munich)
        assertEquals(48.1372, p.lastLocation!!.latitude, 0.0)
        assertEquals(11.5761, p.lastLocation!!.longitude, 0.0)
    }

    @Test fun cacheIsPerLocation() = runTest {
        val p = FakeProvider("a")
        val repo = repo(p)
        repo.load(munich)
        repo.load(oslo)
        assertEquals(2, p.calls)
    }

    @Test fun pruneDropsOldPlacesOnly() = runTest {
        val cache = InMemoryCache()
        val repo = repo(FakeProvider("a"), cache = cache)
        repo.load(oslo)
        now += 4 * 24 * 3600L
        repo.load(munich)
        repo.prune()
        assertEquals(setOf(munich.cacheKey), cache.entries.keys.map { it.second }.toSet())
    }

    @Test fun twoLoadsAtOnceShareOneDownload() = runTest {
        val p = FakeProvider("a", delayMs = 500)
        val repo = repo(p)
        val both = listOf(true, false).map { f -> async { repo.load(munich, forceRefresh = f) } }.awaitAll()
        assertEquals(1, p.calls)
        assertTrue(both.all { it.forecasts.size == 1 })
    }

    @Test fun anEntryFromTheFutureIsNotFresh() = runTest {
        val p = FakeProvider("a")
        val repo = repo(p)
        repo.load(munich)
        now -= 24 * 3600
        repo.load(munich)
        assertEquals(2, p.calls)
    }
}
