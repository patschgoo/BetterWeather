package app.betterweather.core.data.providers

import app.betterweather.core.data.net.HttpClientFactory
import app.betterweather.core.model.Condition
import app.betterweather.core.model.Location
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Tests against a response recorded from api.met.no for Munich on 2026-12-15. */
class MetNorwayProviderTest {
    private lateinit var server: MockWebServer
    private val munich = Location("Munich", 48.1372, 11.5761, "DE")
    private var now = 1_797_354_000L // 2026-12-15T17:00Z
    private val body by lazy { javaClass.getResource("/fixtures/met-norway-munich-complete.json")!!.readText() }

    private fun provider() = MetNorwayProvider(HttpClientFactory.create(), server.url("/").toString().trimEnd('/'), clock = { now })
    private fun ok(headers: Map<String, String> = emptyMap()) =
        MockResponse.Builder().code(200).body(body).apply { headers.forEach { (k, v) -> addHeader(k, v) } }.build()

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.close() }

    @Test fun parsesOneSourceWithHourlySteps() = runTest {
        server.enqueue(ok())
        val f = provider().fetch(munich).single()
        assertEquals("met-norway", f.sourceId)
        assertEquals("MET Norway", f.label)
        assertTrue(f.hourly.size > 60)
        assertTrue(f.hourly.zipWithNext().all { (a, b) -> b.time > a.time })
        val first = f.hourly.first()
        assertEquals(5.0, first.temperatureC!!, 0.0) // 2026-12-15T16:00Z in the recording
        assertEquals(1.3, first.windSpeedMs!!, 0.0)
        assertEquals(Condition.CLEAR, first.condition)
    }

    @Test fun rainIsStoredAtTheEndOfItsHour() = runTest {
        server.enqueue(ok())
        val f = provider().fetch(munich).single()
        // The first step has no previous hour, so no rain value; the second step carries the first hour's rain.
        assertNull(f.hourly.first().precipitationMm)
        assertEquals(0.0, f.hourly[1].precipitationMm!!, 0.0)
    }

    @Test fun sixHourStepsSpreadRainOverSixHours() = runTest {
        server.enqueue(ok())
        val f = provider().fetch(munich).single()
        // The recording's 2026-12-20T18:00Z step has 3.5 mm over the next 6 hours.
        val t0 = java.time.Instant.parse("2026-12-20T18:00:00Z").epochSecond
        val spread = (1..6).map { h -> f.hourly.single { it.time == t0 + h * 3600L }.precipitationMm!! }
        spread.forEach { assertEquals(3.5 / 6, it, 1e-9) }
        assertEquals(3.5, spread.sum(), 1e-9)
        assertTrue(f.hourly.last().time - f.hourly.first().time > 8 * 86_400)
    }

    @Test fun sendsQueryAndUserAgent() = runTest {
        server.enqueue(ok())
        provider().fetch(munich)
        val req = server.takeRequest()
        assertEquals("/weatherapi/locationforecast/2.0/complete", req.url.encodedPath)
        assertEquals("48.1372", req.url.queryParameter("lat"))
        assertEquals("11.5761", req.url.queryParameter("lon"))
        assertTrue(req.headers["User-Agent"]!!.contains("github.com/patschgoo/BetterWeather"))
    }

    @Test fun doesNotAskAgainBeforeExpires() = runTest {
        server.enqueue(ok(mapOf("Expires" to "Tue, 15 Dec 2026 17:30:00 GMT", "Last-Modified" to "Tue, 15 Dec 2026 16:41:00 GMT")))
        val p = provider()
        p.fetch(munich)
        now += 10 * 60
        p.fetch(munich)
        assertEquals(1, server.requestCount)
    }

    @Test fun sendsIfModifiedSinceAndReusesDataOn304() = runTest {
        server.enqueue(ok(mapOf("Expires" to "Tue, 15 Dec 2026 17:30:00 GMT", "Last-Modified" to "Tue, 15 Dec 2026 16:41:00 GMT")))
        server.enqueue(MockResponse.Builder().code(304).build())
        val p = provider()
        val first = p.fetch(munich)
        now += 60 * 60
        val second = p.fetch(munich)
        server.takeRequest()
        assertEquals("Tue, 15 Dec 2026 16:41:00 GMT", server.takeRequest(5, java.util.concurrent.TimeUnit.SECONDS)!!.headers["If-Modified-Since"])
        assertEquals(first, second)
    }

    @Test fun rateLimitGivesReadableError() = runTest {
        server.enqueue(MockResponse.Builder().code(429).build())
        try { provider().fetch(munich); fail() } catch (e: ProviderException) {
            assertEquals("met-norway", e.providerId)
            assertTrue(e.message!!.contains("rate limiting"))
        }
    }

    @Test fun mapsSymbolCodes() {
        assertEquals(Condition.CLEAR, MetNorwayProvider.conditionFromSymbol("clearsky_night"))
        assertEquals(Condition.PARTLY_CLOUDY, MetNorwayProvider.conditionFromSymbol("fair_day"))
        assertEquals(Condition.SHOWERS, MetNorwayProvider.conditionFromSymbol("lightrainshowers_day"))
        assertEquals(Condition.THUNDERSTORM, MetNorwayProvider.conditionFromSymbol("heavyrainandthunder"))
        assertEquals(Condition.SNOW, MetNorwayProvider.conditionFromSymbol("heavysnow"))
        assertEquals(Condition.SLEET, MetNorwayProvider.conditionFromSymbol("lightsleetshowers_night"))
        assertEquals(Condition.DRIZZLE, MetNorwayProvider.conditionFromSymbol("lightrain"))
        assertNull(MetNorwayProvider.conditionFromSymbol(null))
    }
}
