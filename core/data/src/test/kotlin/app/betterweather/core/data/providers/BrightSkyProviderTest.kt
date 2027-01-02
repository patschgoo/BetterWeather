package app.betterweather.core.data.providers

import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.model.Condition
import app.betterweather.core.model.Location
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Tests against a response recorded from api.brightsky.dev for Munich on 2026-12-15. */
class BrightSkyProviderTest {
    private lateinit var server: MockWebServer
    private val munich = Location("Munich", 48.1372, 11.5761, "DE")
    private val now = 1_797_354_900L // 2026-12-15T17:15Z
    private val body by lazy { javaClass.getResource("/fixtures/brightsky-munich.json")!!.readText() }

    private fun provider() = BrightSkyProvider(HttpClientFactory.create(), server.url("/").toString().trimEnd('/'), clock = { now })

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.close() }

    @Test fun parsesAndConvertsWindToMetresPerSecond() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body(body).build())
        val f = provider().fetch(munich).single()
        assertEquals("bright-sky", f.sourceId)
        assertEquals(49, f.hourly.size)
        val first = f.hourly.first()
        assertEquals(1_797_354_000L, first.time)
        assertEquals(6.7, first.temperatureC!!, 0.0)
        assertEquals(3.7 / 3.6, first.windSpeedMs!!, 1e-9)
        // Gusts and rain chance are the recording's next entry (18:00), which describes 17:00 to 18:00.
        assertEquals(9.3 / 3.6, first.windGustMs!!, 1e-9)
        assertEquals(49.0, first.cloudCoverPct!!, 0.0)
        assertEquals(1.0, first.precipitationProbabilityPct!!, 0.0)
        assertEquals(Condition.PARTLY_CLOUDY, first.condition)
    }

    @Test fun sendsTheRightQuery() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body(body).build())
        provider().fetch(munich)
        val url = server.takeRequest().url
        assertEquals("/weather", url.encodedPath)
        assertEquals("2026-12-15T17:00:00Z", url.queryParameter("date"))
        assertEquals("2026-12-25T17:00:00Z", url.queryParameter("last_date"))
        assertEquals("dwd", url.queryParameter("units"))
    }

    @Test fun searchesWiderNearGermany() {
        val p = BrightSkyProvider(HttpClientFactory.create())
        assertTrue(p.nearGermany(munich))
        assertTrue(p.nearGermany(Location("Salzburg", 47.81, 13.04, "AT")))
        assertTrue(p.nearGermany(Location("Somewhere", 50.0, 10.0, null)))
        assertFalse(p.nearGermany(Location("Oslo", 59.91, 10.75, "NO")))
        assertFalse(p.nearGermany(Location("Vienna", 48.21, 16.37, "AT")))
        assertFalse(p.nearGermany(Location("Milan", 45.46, 9.19, "IT")))
    }

    @Test fun triesEveryPlace() {
        val p = BrightSkyProvider(HttpClientFactory.create())
        assertTrue(p.covers(Location("Oslo", 59.91, 10.75, "NO")))
        assertTrue(p.covers(Location("Nowhere", 0.0, -140.0, null)))
    }

    @Test fun asksForCloserStationsAbroad() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body(body).build())
        server.enqueue(MockResponse.Builder().code(200).body(body).build())
        provider().fetch(munich)
        assertEquals("50000", server.takeRequest().url.queryParameter("max_dist"))
        provider().fetch(Location("Oslo", 59.91, 10.75, "NO"))
        assertEquals("25000", server.takeRequest().url.queryParameter("max_dist"))
    }

    @Test fun noStationNearbyIsNoCoverageNotAnError() = runTest {
        server.enqueue(MockResponse.Builder().code(404).body("""{"detail":"No sources match your criteria"}""").build())
        assertTrue(provider().fetch(Location("Open ocean", 0.0, -140.0, null)).isEmpty())
    }

    @Test fun stationWithoutRainAmountsIsLeftOut() = runTest {
        // Like New York's station: temperatures but no rain amounts.
        val dry = body.replace(Regex("\"precipitation\":\\s*[0-9.]+"), "\"precipitation\": null")
        server.enqueue(MockResponse.Builder().code(200).body(dry).build())
        assertTrue(provider().fetch(Location("New York", 40.71, -74.01, "US")).isEmpty())
    }

    @Test fun emptyWeatherListIsAnError() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("""{"weather":[],"sources":[]}""").build())
        try { provider().fetch(munich); fail() } catch (e: ProviderException) {
            assertEquals("bright-sky", e.providerId)
        }
    }

    @Test fun mapsConditions() {
        assertEquals(Condition.RAIN, BrightSkyProvider.conditionFrom("cloudy", "rain"))
        assertEquals(Condition.CLEAR, BrightSkyProvider.conditionFrom("clear-day", "dry"))
        assertEquals(Condition.THUNDERSTORM, BrightSkyProvider.conditionFrom(null, "thunderstorm"))
    }
}
